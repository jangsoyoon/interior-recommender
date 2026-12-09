package com.swacademy.interior.common.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.session.web.http.CookieHttpSessionIdResolver
import org.springframework.session.web.http.CookieSerializer
import org.springframework.session.web.http.HeaderHttpSessionIdResolver
import org.springframework.session.web.http.HttpSessionIdResolver

/**
 * 세션 번호를 어디서 읽을지. 웹은 쿠키(SESSION), 앱은 X-Auth-Token 헤더.
 * 세션 자체(로그인한 회원 번호)는 같은 Redis 저장소에 있고, 전달 방법만 다르다.
 */
@Configuration
class SessionIdConfig {
    @Bean
    fun httpSessionIdResolver(cookieSerializer: ObjectProvider<CookieSerializer>): HttpSessionIdResolver =
        HeaderOrCookieSessionIdResolver(
            CookieHttpSessionIdResolver().apply { cookieSerializer.ifAvailable?.let(::setCookieSerializer) },
        )
}

/**
 * 요청에 X-Auth-Token 헤더가 있으면 앱으로 보고 헤더로, 없으면 웹으로 보고 쿠키로 세션을 주고받는다.
 * 앱 로그인 요청(아직 헤더 없음)도 앱으로 본다. 쿠키를 굳이 심지 않고, 세션 번호는 로그인 API 응답 본문(token)으로 준다.
 */
class HeaderOrCookieSessionIdResolver(
    private val cookie: HttpSessionIdResolver = CookieHttpSessionIdResolver(),
    private val header: HttpSessionIdResolver = HeaderHttpSessionIdResolver.xAuthToken(),
) : HttpSessionIdResolver {

    override fun resolveSessionIds(request: HttpServletRequest): List<String> = pick(request).resolveSessionIds(request)

    override fun setSessionId(request: HttpServletRequest, response: HttpServletResponse, sessionId: String) =
        pick(request).setSessionId(request, response, sessionId)

    override fun expireSession(request: HttpServletRequest, response: HttpServletResponse) =
        pick(request).expireSession(request, response)

    private fun pick(request: HttpServletRequest): HttpSessionIdResolver =
        if (isApp(request)) header else cookie

    companion object {
        const val HEADER = "X-Auth-Token"

        /** 앱 로그인 API (AppLoginController, DevLoginController). 조회용 /api/v1/auth/providers 는 웹도 쓰므로 빼 둔다 */
        /** 웹 서비스 로그인(/api/v1/auth/web/...)은 여기 없어서 쿠키로 간다 (WebLoginController) */
        val APP_LOGIN_PATHS = setOf(
            "/api/v1/auth/kakao", "/api/v1/auth/google", "/api/v1/auth/dev",
            "/api/v1/auth/kakao/web",  // Flutter 웹(개발 확인용)도 앱처럼 토큰을 본문으로 받는다
            "/api/v1/auth/email/sign-up", "/api/v1/auth/email/sign-in",  // 앱 이메일 가입·로그인 (웹은 /api/v1/auth/web/email/...)
        )

        fun isApp(request: HttpServletRequest): Boolean =
            request.getHeader(HEADER) != null || request.requestURI in APP_LOGIN_PATHS
    }
}
