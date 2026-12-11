package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.LinkAnonymousHistoryUseCase
import com.swacademy.interior.member.application.port.`in`.MemberAvatarUseCase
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
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.multipart.MultipartFile
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import java.time.Duration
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
    private val avatars: MemberAvatarUseCase,
) {
    /** 프로필 사진 바꾸기 (multipart "photo") */
    @PostMapping("/avatar", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun changeAvatar(@AuthenticationPrincipal principal: MemberPrincipal, @RequestPart("photo") photo: MultipartFile): MeResponse =
        avatars.change(principal.memberId, photo.bytes).toResponse()

    /** 기본 아이콘(버섯집)으로 되돌리기 */
    @DeleteMapping("/avatar")
    fun resetAvatar(@AuthenticationPrincipal principal: MemberPrincipal): MeResponse =
        avatars.reset(principal.memberId).toResponse()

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

/** 회원 프로필 사진 (로그인 없이 볼 수 있다). 없으면 404 → 화면이 기본 아이콘을 그린다 */
@RestController
@RequestMapping("/api/v1/members")
class MemberAvatarController(
    private val avatars: MemberAvatarUseCase,
) {
    @GetMapping("/{memberId}/avatar")
    fun avatar(@PathVariable memberId: String): ResponseEntity<ByteArray> {
        val found = avatars.avatarOf(memberId) ?: return ResponseEntity.notFound().build()
        // 바꿀 때마다 주소의 ?v= 가 달라지므로 오래 둬도 된다
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(found.contentType))
            .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
            .body(found.bytes)
    }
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
    val memberId: String,
    /** 프로필 사진 주소. 없으면 null (화면이 기본 버섯집 아이콘을 그린다) */
    val avatarUrl: String?,
)

/** provider: 처음 가입한 방법 (KAKAO / GOOGLE / DEV / EMAIL). 지금 연결된 방법은 /api/v1/me/login-methods */
fun Member.toResponse() = MeResponse(nickname, joinedVia.name, joinedAt, interactionKey(), id, avatarUrl())

/** 파일 이름(바꿀 때마다 달라짐)을 ?v= 로 붙여 브라우저 캐시가 예전 사진을 보여 주지 않게 */
fun Member.avatarUrl(): String? =
    avatarPath?.let { "/api/v1/members/$id/avatar?v=${it.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.').substringAfterLast('-')}" }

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
