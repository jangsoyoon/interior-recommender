package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.SignInCommand
import com.swacademy.interior.member.application.port.`in`.SignInUseCase
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtClaimNames
import org.springframework.security.oauth2.jwt.JwtClaimValidator
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.stereotype.Component
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.body
import java.time.Duration

/*
 * 앱(Flutter) 로그인.
 *
 * 웹은 서버가 카카오·구글로 리다이렉트하는 OAuth2 로그인(oauth 프로필)을 쓰지만,
 * 앱은 카카오·구글 SDK로 직접 로그인하고 받은 토큰을 서버에 넘긴다. 서버는 그 토큰을 제공자에게 확인한 뒤
 * 우리 회원으로 로그인시키고, 세션 번호를 응답 본문(token)으로 돌려준다. 앱은 이후 요청마다 X-Auth-Token 헤더에 담는다.
 *
 *   POST /api/v1/auth/kakao  { "accessToken": "..." }   카카오 SDK 액세스 토큰
 *   POST /api/v1/auth/google { "idToken": "..." }       구글 로그인 ID 토큰 (JWT)
 *   POST /api/v1/auth/dev    { "name": "테스터" }       devlogin 프로필에서만 (DevLoginController)
 *
 * 웹(Flutter 웹)은 카카오 SDK v2가 웹 로그인을 지원하지 않아서, 브라우저가 카카오 로그인 화면으로 갔다가
 * 인가 코드를 들고 돌아오면 서버가 그 코드를 토큰으로 바꾼다 (KakaoWebLogin.kt).
 *   GET  /api/v1/auth/kakao/web/authorize-url?redirectUri=&state=   → { "url": "https://kauth.kakao.com/..." }
 *   POST /api/v1/auth/kakao/web { "code": "...", "redirectUri": "..." }
 *   → 200 { "token": "<세션 번호>", "member": { nickname, provider, joinedAt, interactionKey } }
 *
 * 받은 토큰은 확인에만 쓰고 저장하지 않는다. 세션에는 회원 번호만 남는다 (MemberPrincipal).
 */

@ConfigurationProperties(prefix = "interior.app-login")
data class AppLoginProperties(
    /** 카카오 앱 ID(숫자). 다른 앱에서 발급된 토큰을 거르려고 비교한다. 비우면 카카오 앱 로그인은 꺼진다 */
    val kakaoAppId: Long? = null,
    /** 구글 ID 토큰의 aud 로 허용할 클라이언트 ID들. 비우면 구글 앱 로그인은 꺼진다 */
    val googleClientIds: List<String> = emptyList(),
    /** 웹 카카오 로그인: REST API 키. 인가 코드를 토큰으로 바꿀 때 쓴다. 비우면 웹 카카오 로그인은 꺼진다 */
    val kakaoRestApiKey: String? = null,
    /** 웹 카카오 로그인: REST API 키의 클라이언트 시크릿 (콘솔에서 켜 둔 경우만) */
    val kakaoClientSecret: String? = null,
    /** 웹 카카오 로그인: 로그인 후 돌아올 화면 주소들. 콘솔의 카카오 로그인 리다이렉트 URI 와 같아야 한다 */
    val kakaoWebRedirectUris: List<String> = emptyList(),
    /** 웹 카카오 계정 로그아웃 후 돌아올 주소들. 콘솔의 로그아웃 리다이렉트 URI 와 같아야 한다 */
    val kakaoWebLogoutRedirectUris: List<String> = emptyList(),
)

@Configuration
@EnableConfigurationProperties(AppLoginProperties::class)
class AppLoginConfig

/** 제공자가 확인해 준 사람. subject 는 제공자 안에서의 회원 번호 */
data class VerifiedIdentity(val subject: String, val nickname: String?)

/** 제공자 토큰 확인. 제공자마다 하나 */
interface ProviderTokenVerifier {
    val provider: AuthProvider

    /** 설정이 없어 쓸 수 없으면 false */
    fun enabled(): Boolean

    /** 확인되지 않으면 AppLoginException.InvalidToken */
    fun verify(token: String): VerifiedIdentity
}

sealed class AppLoginException(message: String) : RuntimeException(message) {
    class InvalidToken(provider: AuthProvider, reason: String) : AppLoginException("$provider 토큰 확인 실패: $reason")
    class ProviderDisabled(provider: AuthProvider) : AppLoginException("$provider 앱 로그인이 설정되지 않았습니다")
    class RedirectNotAllowed(redirectUri: String) : AppLoginException("허용되지 않은 돌아올 주소입니다: $redirectUri")
}

/**
 * 카카오: 1) 토큰 정보(access_token_info)로 우리 앱에서 발급된 토큰인지(app_id) 확인
 *        2) 사용자 정보(/v2/user/me)로 회원 번호·닉네임을 받는다 (웹 로그인과 같은 응답 모양이라 ProviderProfile 재사용)
 */
@Component
class KakaoTokenVerifier(
    private val properties: AppLoginProperties,
) : ProviderTokenVerifier {
    override val provider = AuthProvider.KAKAO

    private val client = RestClient.builder()
        .baseUrl("https://kapi.kakao.com")
        .requestFactory(SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(Duration.ofSeconds(3))
            setReadTimeout(Duration.ofSeconds(5))
        })
        .build()

    override fun enabled(): Boolean = properties.kakaoAppId != null

    override fun verify(token: String): VerifiedIdentity {
        val appId = properties.kakaoAppId ?: throw AppLoginException.ProviderDisabled(provider)
        try {
            val info = get<Map<String, Any?>>("/v1/user/access_token_info", token)
            checkIssuedFor(info, appId)
            val me = get<Map<String, Any?>>("/v2/user/me", token)
            val (subject, nickname) = ProviderProfile.extract(provider, me)
            if (subject != info["id"]?.toString()) throw AppLoginException.InvalidToken(provider, "토큰 정보와 사용자 번호가 다름")
            return VerifiedIdentity(subject, nickname)
        } catch (e: HttpClientErrorException) {
            // 401(만료·잘못된 토큰), 400 등. 카카오 장애(5xx)는 그대로 올려 500으로 둔다
            throw AppLoginException.InvalidToken(provider, "카카오 응답 ${e.statusCode.value()}")
        }
    }

    private inline fun <reified T : Any> get(path: String, token: String): T =
        client.get().uri(path)
            .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            .retrieve()
            .body<T>() ?: throw AppLoginException.InvalidToken(provider, "빈 응답")

    companion object {
        /** access_token_info 응답 { id, expires_in, app_id } 의 app_id 가 우리 앱인지 */
        fun checkIssuedFor(info: Map<String, Any?>, appId: Long) {
            val issuedFor = (info["app_id"] as? Number)?.toLong()
            if (issuedFor != appId) {
                throw AppLoginException.InvalidToken(AuthProvider.KAKAO, "다른 앱에서 발급된 토큰 (app_id=$issuedFor)")
            }
        }
    }
}

/**
 * 구글: ID 토큰(JWT)을 구글 공개키(JWKS)로 서명 확인하고 iss·aud·만료를 본다. 구글 서버를 매번 부르지 않는다 (공개키는 캐시).
 */
@Component
class GoogleIdTokenVerifier(
    private val properties: AppLoginProperties,
) : ProviderTokenVerifier {
    override val provider = AuthProvider.GOOGLE

    private val decoder by lazy {
        NimbusJwtDecoder.withJwkSetUri(JWKS_URI).build().apply {
            setJwtValidator(validator(properties.googleClientIds.toSet()))
        }
    }

    override fun enabled(): Boolean = properties.googleClientIds.isNotEmpty()

    override fun verify(token: String): VerifiedIdentity {
        if (!enabled()) throw AppLoginException.ProviderDisabled(provider)
        val jwt = try {
            decoder.decode(token)
        } catch (e: JwtException) {
            throw AppLoginException.InvalidToken(provider, e.message ?: "ID 토큰 확인 실패")
        }
        return VerifiedIdentity(jwt.subject, jwt.getClaimAsString("name"))
    }

    companion object {
        const val JWKS_URI = "https://www.googleapis.com/oauth2/v3/certs"
        val ISSUERS = setOf("accounts.google.com", "https://accounts.google.com")

        /** 만료(exp·nbf) + 발급자(iss) + 우리 클라이언트용(aud) + 회원 번호(sub) 있음 */
        fun validator(clientIds: Set<String>): OAuth2TokenValidator<Jwt> = DelegatingOAuth2TokenValidator(
            JwtTimestampValidator(),
            JwtClaimValidator<Any?>(JwtClaimNames.ISS) { it?.toString() in ISSUERS },
            JwtClaimValidator<Any?>(JwtClaimNames.AUD) { aud ->
                when (aud) {
                    is Collection<*> -> aud.any { it?.toString() in clientIds }
                    else -> aud?.toString() in clientIds
                }
            },
            JwtClaimValidator<Any?>(JwtClaimNames.SUB) { !it?.toString().isNullOrBlank() },
        )
    }
}

/** 로그인 성공 처리: 세션 번호를 새로 받고(세션 고정 방지) 회원을 세션에 넣는다. 웹·앱·테스트 로그인이 같이 쓴다 */
internal object LoginSession {
    private val contexts = HttpSessionSecurityContextRepository()

    /** 새 세션 번호를 돌려준다. 앱은 이 값을 X-Auth-Token 으로 보낸다 */
    fun open(memberId: String, request: HttpServletRequest, response: HttpServletResponse): String {
        val principal = MemberPrincipal(memberId)
        val context = SecurityContextHolder.createEmptyContext().apply {
            authentication = UsernamePasswordAuthenticationToken(principal, null, principal.authorities)
        }
        request.getSession(false)?.let { request.changeSessionId() }  // 로그인 전 세션 번호를 이어 쓰지 않게
        SecurityContextHolder.setContext(context)
        contexts.saveContext(context, request, response)
        return request.getSession(true).id
    }
}

/** 제공자 토큰을 확인하고 우리 회원으로 가입·로그인시킨다. 앱 로그인과 웹 로그인이 같이 쓴다 */
@Component
class ProviderLogin(
    private val signIn: SignInUseCase,
    verifiers: List<ProviderTokenVerifier>,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val verifiers = verifiers.associateBy { it.provider }

    init {
        val on = verifiers.filter { it.enabled() }.map { it.provider }
        log.info("앱·웹 로그인 사용: {}", on.ifEmpty { "없음 (interior.app-login 설정 필요)" })
    }

    fun signIn(provider: AuthProvider, token: String): Member {
        val identity = verify(provider, token)
        return signIn.signIn(SignInCommand(provider, identity.subject, identity.nickname))
    }

    /** 토큰만 확인한다 (계정 연결: 로그인하지 않고 지금 회원에 붙인다) */
    fun verify(provider: AuthProvider, token: String): VerifiedIdentity {
        val verifier = verifiers[provider]?.takeIf { it.enabled() } ?: throw AppLoginException.ProviderDisabled(provider)
        return verifier.verify(token)
    }
}

/** 앱 로그인: 세션 번호를 응답 본문(token)으로 준다. 앱은 이후 X-Auth-Token 헤더로 보낸다 */
@RestController
@RequestMapping("/api/v1/auth")
class AppLoginController(
    private val providerLogin: ProviderLogin,
    private val kakaoWeb: KakaoWebLogin,
) {
    @PostMapping("/kakao")
    fun kakao(
        @Valid @RequestBody body: KakaoAppLoginRequest,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): AppLoginResponse = login(AuthProvider.KAKAO, body.accessToken, request, response)

    @PostMapping("/google")
    fun google(
        @Valid @RequestBody body: GoogleAppLoginRequest,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): AppLoginResponse = login(AuthProvider.GOOGLE, body.idToken, request, response)

    /** 브라우저 카카오 로그인 화면 주소 (웹·Flutter 웹 공통). 화면이 만든 state 를 그대로 붙여 주고, 돌아왔을 때 화면이 확인한다 */
    /** forceLogin=true 면 카카오 로그인 상태와 상관없이 아이디 입력 화면부터 (다른 카카오 계정으로 로그인) */
    /** 브라우저의 카카오 로그인까지 끊는 주소 ("카카오 계정에서도 로그아웃", 공용 PC). 우리 세션 로그아웃은 /api/v1/logout */
    @GetMapping("/kakao/web/logout-url")
    fun kakaoWebLogoutUrl(@RequestParam redirectUri: String): KakaoAuthorizeUrlResponse =
        KakaoAuthorizeUrlResponse(kakaoWeb.logoutUrl(redirectUri))

    @GetMapping("/kakao/web/authorize-url")
    fun kakaoWebAuthorizeUrl(
        @RequestParam redirectUri: String,
        @RequestParam state: String,
        @RequestParam(defaultValue = "false") forceLogin: Boolean,
    ): KakaoAuthorizeUrlResponse = KakaoAuthorizeUrlResponse(kakaoWeb.authorizeUrl(redirectUri, state, forceLogin))

    /** Flutter 웹(개발 확인용): 인가 코드로 로그인하고 토큰을 본문으로. 웹 서비스(Next.js)는 /api/v1/auth/web/kakao (쿠키) */
    @PostMapping("/kakao/web")
    fun kakaoWeb(
        @Valid @RequestBody body: KakaoWebLoginRequest,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): AppLoginResponse = login(AuthProvider.KAKAO, kakaoWeb.exchange(body.code, body.redirectUri), request, response)

    private fun login(
        provider: AuthProvider,
        token: String,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): AppLoginResponse {
        val member = providerLogin.signIn(provider, token)
        return AppLoginResponse(LoginSession.open(member.id, request, response), member.toResponse())
    }
}

data class KakaoAppLoginRequest(@field:NotBlank val accessToken: String)

data class GoogleAppLoginRequest(@field:NotBlank val idToken: String)

data class KakaoWebLoginRequest(@field:NotBlank val code: String, @field:NotBlank val redirectUri: String)

data class KakaoAuthorizeUrlResponse(val url: String)

data class DevAppLoginRequest(@field:NotBlank val name: String = "테스터")

data class AppLoginResponse(
    /** 세션 번호. 앱은 이후 요청마다 X-Auth-Token 헤더로 보낸다 (14일, 쓰는 동안 연장) */
    val token: String,
    val member: MeResponse,
)
