package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.LinkAnonymousHistoryUseCase
import com.swacademy.interior.member.application.port.`in`.ManageMemberUseCase
import com.swacademy.interior.member.application.port.`in`.NicknameCheck
import com.swacademy.interior.member.application.port.`in`.NicknameCheckUseCase
import org.springframework.web.bind.annotation.RequestParam
import com.swacademy.interior.member.domain.Member
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.beans.factory.ObjectProvider
import org.springframework.core.env.Environment
import org.springframework.core.env.Profiles
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/** 로그인한 회원 본인 (/api/v1/me 아래는 로그인이 필요하다: SecurityConfig) */
@RestController
@RequestMapping("/api/v1/me")
class MeController(
    private val manage: ManageMemberUseCase,
    private val linker: LinkAnonymousHistoryUseCase,
) {
    @GetMapping
    fun me(@AuthenticationPrincipal principal: MemberPrincipal): MeResponse =
        manage.get(principal.memberId).toResponse()

    @PatchMapping
    fun rename(@AuthenticationPrincipal principal: MemberPrincipal, @Valid @RequestBody request: RenameRequest): MeResponse =
        manage.rename(principal.memberId, request.nickname).toResponse()

    /** 탈퇴: 회원 정보를 지우고 로그아웃한다. 행동 기록은 가명 키로만 남는다 */
    @DeleteMapping
    fun withdraw(@AuthenticationPrincipal principal: MemberPrincipal, request: HttpServletRequest): ResponseEntity<Void> {
        manage.withdraw(principal.memberId)
        request.getSession(false)?.invalidate()
        SecurityContextHolder.clearContext()
        return ResponseEntity.noContent().build()
    }

    /** 로그인 전 가명 ID를 이 회원에 연결 (화면이 로그인 직후 한 번 부른다) */
    @PostMapping("/anonymous-links")
    fun linkAnonymous(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @Valid @RequestBody request: AnonymousLinkRequest,
    ): AnonymousLinkResponse = AnonymousLinkResponse(linker.link(principal.memberId, request.anonymousId))
}

/** 로그인 없이 볼 수 있는 인증 정보: 켜져 있는 로그인 방법 (화면이 버튼을 그릴 때), 닉네임 확인 */
@RestController
@RequestMapping("/api/v1/auth")
class AuthInfoController(
    private val clients: ObjectProvider<ClientRegistrationRepository>,
    private val environment: Environment,
    private val nicknameCheck: NicknameCheckUseCase,
) {
    /**
     * 닉네임을 쓸 수 있는지 (가입·변경 화면이 입력하는 동안). 로그인했으면 자기 닉네임은 쓸 수 있다고 답한다.
     * → { valid, available, reason }
     */
    @GetMapping("/nickname-check")
    fun checkNickname(
        @RequestParam nickname: String,
        @AuthenticationPrincipal principal: MemberPrincipal?,
    ): NicknameCheck = nicknameCheck.check(nickname, principal?.memberId)

    @GetMapping("/providers")
    fun providers(): List<ProviderResponse> {
        val registrations = (clients.ifAvailable as? Iterable<*>)?.filterIsInstance<ClientRegistration>().orEmpty()
        val oauth = registrations.map { ProviderResponse(it.registrationId, "/oauth2/authorization/${it.registrationId}") }
        // devlogin 프로필이면 테스트 로그인도 보여 준다 (DevLoginController)
        val dev = if (environment.acceptsProfiles(Profiles.of("devlogin"))) listOf(ProviderResponse("dev", "/dev/login")) else emptyList()
        return oauth + dev
    }
}

data class MeResponse(
    val nickname: String,
    val provider: String,
    val joinedAt: Instant,
    /** 행동 기록에 쓰는 가명 키 (화면이 로그인 후 이 값으로 기록을 보낸다) */
    val interactionKey: String,
)

/** provider: 처음 가입한 방법 (KAKAO / GOOGLE / DEV / EMAIL). 지금 연결된 방법은 /api/v1/me/login-methods */
fun Member.toResponse() = MeResponse(nickname, joinedVia.name, joinedAt, interactionKey())

data class RenameRequest(
    @field:NotBlank @field:Size(min = 2, max = 20)
    val nickname: String,
)

data class AnonymousLinkRequest(
    @field:NotBlank @field:Size(max = 64)
    val anonymousId: String,
)

data class AnonymousLinkResponse(val linked: Boolean)

data class ProviderResponse(val id: String, val loginUrl: String)
