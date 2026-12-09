package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.domain.AuthProvider
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 웹 서비스(Next.js) 로그인. 앱 로그인과 같은 확인을 거치지만 세션은 쿠키(SESSION, HttpOnly)로만 준다.
 * 세션 번호를 본문에 넣지 않아서 화면 자바스크립트가 읽을 수 없다 (XSS 로 세션을 훔쳐 가지 못하게).
 *
 *   POST /api/v1/auth/web/kakao  { "code": "...", "redirectUri": "..." }  카카오 인가 코드 (주소는 /api/v1/auth/kakao/web/authorize-url)
 *   POST /api/v1/auth/web/google { "idToken": "..." }                      구글 로그인 버튼이 준 ID 토큰
 *   → 200 { nickname, provider, joinedAt, interactionKey } + Set-Cookie: SESSION
 *
 * 이 경로는 X-Auth-Token 헤더 없이 오므로 HeaderOrCookieSessionIdResolver 가 웹(쿠키)으로 본다.
 */
@RestController
@RequestMapping("/api/v1/auth/web")
class WebLoginController(
    private val providerLogin: ProviderLogin,
    private val kakaoWeb: KakaoWebLogin,
) {
    @PostMapping("/kakao")
    fun kakao(
        @Valid @RequestBody body: KakaoWebLoginRequest,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): MeResponse = login(AuthProvider.KAKAO, kakaoWeb.exchange(body.code, body.redirectUri), request, response)

    @PostMapping("/google")
    fun google(
        @Valid @RequestBody body: GoogleAppLoginRequest,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): MeResponse = login(AuthProvider.GOOGLE, body.idToken, request, response)

    private fun login(
        provider: AuthProvider,
        token: String,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): MeResponse {
        val member = providerLogin.signIn(provider, token)
        LoginSession.open(member.id, request, response)
        return member.toResponse()
    }
}
