package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.AddEmailCommand
import com.swacademy.interior.member.application.port.`in`.LoginMethodUseCase
import com.swacademy.interior.member.application.port.`in`.LoginMethods
import com.swacademy.interior.member.domain.AuthProvider
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 로그인 방법 연결 (계정 통합). 로그인한 회원만 (/api/v1/me 아래).
 * 다른 회원에 연결된 카카오·구글이면 409(MEM-409-002, otherNickname·otherKeepsAccount). 본인이 확인하면 takeOver: true 로 다시 보낸다.
 *
 *   GET    /api/v1/me/login-methods                    → { email, providers: [KAKAO, GOOGLE] }
 *   POST   /api/v1/me/login-methods/kakao   웹 { code, redirectUri } / 앱 { accessToken }
 *   POST   /api/v1/me/login-methods/google  { idToken }
 *   POST   /api/v1/me/login-methods/email   { verificationId, email, password }  (이메일 인증은 /api/v1/auth/email/code·verify)
 *   DELETE /api/v1/me/login-methods/{kakao|google}
 *
 * 연결은 로그인하지 않는다: 제공자 토큰을 확인해서 지금 회원에 붙이기만 한다. 세션은 그대로.
 */
@RestController
@RequestMapping("/api/v1/me/login-methods")
class LoginMethodController(
    private val methods: LoginMethodUseCase,
    private val providerLogin: ProviderLogin,
    private val kakaoWeb: KakaoWebLogin,
) {
    @GetMapping
    fun list(@AuthenticationPrincipal principal: MemberPrincipal): LoginMethodsResponse =
        methods.loginMethods(principal.memberId).toResponse()

    @PostMapping("/kakao")
    fun linkKakao(@AuthenticationPrincipal principal: MemberPrincipal, @RequestBody body: KakaoLinkRequest): LoginMethodsResponse {
        val accessToken = when {
            !body.accessToken.isNullOrBlank() -> body.accessToken
            !body.code.isNullOrBlank() && !body.redirectUri.isNullOrBlank() -> kakaoWeb.exchange(body.code, body.redirectUri)
            else -> throw IllegalArgumentException("accessToken 또는 code·redirectUri 가 필요합니다")
        }
        return link(principal, AuthProvider.KAKAO, accessToken, body.takeOver)
    }

    @PostMapping("/google")
    fun linkGoogle(@AuthenticationPrincipal principal: MemberPrincipal, @Valid @RequestBody body: GoogleLinkRequest): LoginMethodsResponse =
        link(principal, AuthProvider.GOOGLE, body.idToken, body.takeOver)

    @PostMapping("/email")
    fun addEmail(@AuthenticationPrincipal principal: MemberPrincipal, @Valid @RequestBody body: AddEmailRequest): LoginMethodsResponse {
        methods.addEmail(principal.memberId, AddEmailCommand(body.verificationId, body.email, body.password))
        return methods.loginMethods(principal.memberId).toResponse()
    }

    @DeleteMapping("/{provider}")
    fun unlink(@AuthenticationPrincipal principal: MemberPrincipal, @PathVariable provider: String): LoginMethodsResponse {
        methods.unlinkSocial(principal.memberId, socialProvider(provider))
        return methods.loginMethods(principal.memberId).toResponse()
    }

    /** takeOver: 다른 회원에 연결돼 있으면 이 회원으로 옮긴다 (방금 제공자 로그인을 통과했으므로 본인) */
    private fun link(principal: MemberPrincipal, provider: AuthProvider, token: String, takeOver: Boolean): LoginMethodsResponse {
        val identity = providerLogin.verify(provider, token)
        methods.linkSocial(principal.memberId, provider, identity.subject, takeOver)
        return methods.loginMethods(principal.memberId).toResponse()
    }

    private fun socialProvider(raw: String): AuthProvider = when (raw.lowercase()) {
        "kakao" -> AuthProvider.KAKAO
        "google" -> AuthProvider.GOOGLE
        else -> throw IllegalArgumentException("끊을 수 있는 로그인 방법이 아닙니다: $raw")
    }
}

data class KakaoLinkRequest(
    val accessToken: String? = null,
    val code: String? = null,
    val redirectUri: String? = null,
    val takeOver: Boolean = false,
)

data class GoogleLinkRequest(@field:NotBlank val idToken: String, val takeOver: Boolean = false)

data class AddEmailRequest(
    @field:NotBlank val verificationId: String,
    @field:NotBlank @field:Size(max = 254) val email: String,
    @field:NotBlank @field:Size(max = 64) val password: String,
)

data class LoginMethodsResponse(val email: String?, val providers: List<String>)

fun LoginMethods.toResponse() = LoginMethodsResponse(email, socialProviders.map { it.name })
