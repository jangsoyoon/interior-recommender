package com.swacademy.interior.common.web

import com.swacademy.interior.member.adapter.`in`.web.MemberOAuth2UserService
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.security.config.Customizer
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler
import org.springframework.security.web.csrf.CookieCsrfTokenRepository
import org.springframework.security.web.csrf.CsrfFilter
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler
import org.springframework.security.web.util.matcher.RequestMatcher
import org.springframework.web.filter.OncePerRequestFilter
import java.security.MessageDigest

/**
 * 보안 규칙 (경로 표기는 "아래 전부"라는 뜻. Kotlin은 주석 안의 슬래시+별 두 개를 중첩 주석으로 보므로 쓰지 않는다)
 *  - /api/v1/me 아래 전부 : 로그인 필요 (회원 본인 정보)
 *  - /internal 아래 전부  : 워커·배치만. X-Internal-Token 헤더가 설정값과 같아야 한다 (세션 없이 요청마다 확인)
 *  - 나머지           : 로그인 없이 사용 (추천·분석·검색은 써 보게 두고, 저장할 때 로그인을 권한다)
 *
 * 로그인: 카카오·구글 간편 로그인(OAuth2). 'oauth' 프로필로 클라이언트 설정을 넣었을 때만 켜진다.
 * 세션 전달: 웹은 쿠키, 앱은 X-Auth-Token 헤더 (SessionIdConfig). 앱 로그인은 /api/v1/auth 아래 (AppLoginController)
 * CSRF: 화면이 같은 서버에서 나가므로 쿠키(XSRF-TOKEN) → 헤더(X-XSRF-TOKEN) 방식. 앱 요청과 로그인 API는 제외.
 *       행동 기록(/api/v1/events)은 페이지를 닫을 때 sendBeacon(헤더 불가)으로도 보내서 제외한다 (기록만 하는 API)
 * 인증이 없을 때는 로그인 페이지로 보내지 않고 401을 준다 (화면이 판단해서 로그인 버튼을 띄운다)
 */
@Configuration
@EnableConfigurationProperties(InternalApiProperties::class)
class SecurityConfig {
    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        internalApi: InternalApiProperties,
        clients: ObjectProvider<ClientRegistrationRepository>,
        memberLogin: MemberOAuth2UserService,
    ): SecurityFilterChain {
        http.authorizeHttpRequests {
            it.requestMatchers("/internal/**").hasRole("INTERNAL")
                .requestMatchers("/api/v1/me", "/api/v1/me/**").authenticated()
                .anyRequest().permitAll()
        }
        http.addFilterBefore(InternalTokenFilter(internalApi.token), UsernamePasswordAuthenticationFilter::class.java)

        http.csrf {
            it.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(CsrfTokenRequestAttributeHandler())
                .ignoringRequestMatchers("/internal/**", "/api/v1/events", "/api/v1/auth/**")
                // 앱(X-Auth-Token 헤더)은 쿠키를 쓰지 않아서, 다른 사이트가 사용자 몰래 요청을 보내는 CSRF가 성립하지 않는다
                .ignoringRequestMatchers(RequestMatcher { HeaderOrCookieSessionIdResolver.isApp(it) })
        }
        http.addFilterAfter(CsrfCookieFilter(), CsrfFilter::class.java)
        http.cors(Customizer.withDefaults())  // CorsConfig 의 허용 출처 (기본은 없음)

        http.exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
        http.logout {
            it.logoutUrl("/api/v1/logout")
                .logoutSuccessHandler(HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
        }

        if (clients.ifAvailable != null) {
            http.oauth2Login {
                it.userInfoEndpoint { endpoint -> endpoint.userService(memberLogin) }
                    .successHandler(SimpleUrlAuthenticationSuccessHandler("/?login=success"))
                    .failureHandler(SimpleUrlAuthenticationFailureHandler("/?login=failed"))
            }
            log.info("간편 로그인 사용 (oauth 프로필)")
        } else {
            log.warn("간편 로그인 설정이 없어 로그인 없이 동작합니다 (SPRING_PROFILES_ACTIVE=oauth 와 클라이언트 키 필요)")
        }
        if (internalApi.token.isBlank()) {
            log.warn("interior.internal.token 이 비어 있어 /internal API(워커·내보내기)가 모두 거절됩니다")
        }
        return http.build()
    }
}

@ConfigurationProperties(prefix = "interior.internal")
data class InternalApiProperties(
    /** 워커·배치가 X-Internal-Token 헤더로 보내는 값. 비우면 /internal 은 모두 거절 */
    val token: String = "",
)

/**
 * /internal 요청의 X-Internal-Token 이 설정값과 같으면 이 요청에 한해 INTERNAL 권한을 준다.
 * 세션에 저장하지 않는다 (요청마다 확인). 비교는 시간 차이로 값을 추측할 수 없게 고정 시간 비교.
 */
class InternalTokenFilter(private val token: String) : OncePerRequestFilter() {
    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        !request.requestURI.startsWith("/internal/")

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val given = request.getHeader(HEADER)
        if (token.isNotBlank() && given != null &&
            MessageDigest.isEqual(given.toByteArray(), token.toByteArray())
        ) {
            val auth = UsernamePasswordAuthenticationToken("internal-worker", null, listOf(SimpleGrantedAuthority("ROLE_INTERNAL")))
            val context = SecurityContextHolder.createEmptyContext().apply { authentication = auth }
            SecurityContextHolder.setContext(context)
        }
        chain.doFilter(request, response)
    }

    companion object {
        const val HEADER = "X-Internal-Token"
    }
}

/** 쿠키 기반 CSRF 토큰을 첫 요청부터 내려보내도록 토큰을 한 번 읽어 둔다 (지연 로딩이라 안 읽으면 쿠키가 안 생김) */
class CsrfCookieFilter : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        (request.getAttribute(CsrfToken::class.java.name) as? CsrfToken)?.token
        chain.doFilter(request, response)
    }
}
