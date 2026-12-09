package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.AddEmailCommand
import com.swacademy.interior.member.application.port.`in`.LoginMethodUseCase
import com.swacademy.interior.member.application.port.`in`.LoginMethods
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.MemberException
import jakarta.servlet.http.HttpSession
import java.io.Serializable
import java.time.Duration
import java.time.Instant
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
 * 다른 회원에 연결된 카카오·구글이면 409(MEM-409-002, otherNickname·otherKeepsAccount).
 * 이때 확인을 마친 제공자 회원 번호를 이 세션에 5분 동안 맡아 두고, 본인이 확인하면
 *   POST /api/v1/me/login-methods/pending/take-over
 * 로 다시 로그인하지 않고 옮긴다 (카카오 인가 코드는 일회용이라 다시 보낼 수 없다).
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
    fun linkKakao(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @RequestBody body: KakaoLinkRequest,
        session: HttpSession,
    ): LoginMethodsResponse {
        val accessToken = when {
            !body.accessToken.isNullOrBlank() -> body.accessToken
            !body.code.isNullOrBlank() && !body.redirectUri.isNullOrBlank() -> kakaoWeb.exchange(body.code, body.redirectUri)
            else -> throw IllegalArgumentException("accessToken 또는 code·redirectUri 가 필요합니다")
        }
        return link(principal, AuthProvider.KAKAO, accessToken, body.takeOver, session)
    }

    @PostMapping("/google")
    fun linkGoogle(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @Valid @RequestBody body: GoogleLinkRequest,
        session: HttpSession,
    ): LoginMethodsResponse = link(principal, AuthProvider.GOOGLE, body.idToken, body.takeOver, session)

    /** 409 로 맡아 둔 연결을 이 회원으로 옮긴다. 없거나 5분이 지났으면 다시 연결하라고 알린다 */
    @PostMapping("/pending/take-over")
    fun takeOverPending(@AuthenticationPrincipal principal: MemberPrincipal, session: HttpSession): LoginMethodsResponse {
        val pending = session.getAttribute(PENDING_LINK) as? PendingLink
        session.removeAttribute(PENDING_LINK)
        check(pending != null && pending.isFor(principal.memberId)) { "옮길 연결 요청이 없거나 시간이 지났어요. 다시 연결해 주세요" }
        methods.linkSocial(principal.memberId, pending.provider, pending.providerSubject, takeOver = true)
        return methods.loginMethods(principal.memberId).toResponse()
    }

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
    private fun link(
        principal: MemberPrincipal,
        provider: AuthProvider,
        token: String,
        takeOver: Boolean,
        session: HttpSession,
    ): LoginMethodsResponse {
        val identity = providerLogin.verify(provider, token)
        try {
            methods.linkSocial(principal.memberId, provider, identity.subject, takeOver)
        } catch (e: MemberException.IdentityInUse) {
            // 본인 확인은 방금 끝났다. 옮기기를 누르면 다시 로그인하지 않게 이 세션에만 잠깐 맡아 둔다
            session.setAttribute(PENDING_LINK, PendingLink(principal.memberId, provider, identity.subject, Instant.now().plus(PENDING_TTL)))
            throw e
        }
        return methods.loginMethods(principal.memberId).toResponse()
    }

    private fun socialProvider(raw: String): AuthProvider = when (raw.lowercase()) {
        "kakao" -> AuthProvider.KAKAO
        "google" -> AuthProvider.GOOGLE
        else -> throw IllegalArgumentException("끊을 수 있는 로그인 방법이 아닙니다: $raw")
    }
}

/** 옮기기를 기다리는 연결 (세션에 저장되므로 Serializable). 이 회원만, 5분 안에만 쓸 수 있다 */
data class PendingLink(
    val memberId: String,
    val provider: AuthProvider,
    val providerSubject: String,
    val expiresAt: Instant,
) : Serializable {
    fun isFor(memberId: String, now: Instant = Instant.now()): Boolean = this.memberId == memberId && now.isBefore(expiresAt)
}

private const val PENDING_LINK = "roomate.pendingLink"
private val PENDING_TTL: Duration = Duration.ofMinutes(5)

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
