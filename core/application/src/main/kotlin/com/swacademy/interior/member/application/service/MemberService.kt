package com.swacademy.interior.member.application.service

import com.swacademy.interior.member.application.port.`in`.LinkAnonymousHistoryUseCase
import com.swacademy.interior.member.application.port.`in`.ManageMemberUseCase
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.member.application.port.`in`.NicknameCheck
import com.swacademy.interior.member.application.port.`in`.NicknameCheckUseCase
import com.swacademy.interior.member.application.port.`in`.SignInCommand
import com.swacademy.interior.member.application.port.`in`.SignInUseCase
import com.swacademy.interior.member.application.port.out.AnonymousLinkRepository
import com.swacademy.interior.member.application.port.out.AvatarStoragePort
import com.swacademy.interior.member.application.port.out.MemberIdentityRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.application.port.out.PasswordCredentialRepository
import com.swacademy.interior.member.application.port.out.SocialUnlinkPort
import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import com.swacademy.interior.member.domain.MemberIdentity
import com.swacademy.interior.member.domain.Nickname
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class MemberService(
    private val members: MemberRepository,
    private val anonymousLinks: AnonymousLinkRepository,
    private val identities: MemberIdentityRepository,
    private val credentials: PasswordCredentialRepository,
    private val socialUnlink: SocialUnlinkPort,
    private val avatarStorage: AvatarStoragePort,
) : SignInUseCase, ManageMemberUseCase, LinkAnonymousHistoryUseCase, MemberDirectoryUseCase, NicknameCheckUseCase {

    private val nicknames = UniqueNickname(members)

    /**
     * 같은 (제공자, 제공자 번호)는 한 회원. 연결된 회원이 없으면 새로 가입한다.
     * 탈퇴하면 연결을 지우므로 같은 계정으로 다시 로그인하면 새 회원이 된다.
     * 처음 로그인이 동시에 두 번 오면 DB의 (provider, provider_subject) 유일 제약이 두 번째를 막는다.
     */
    override fun signIn(command: SignInCommand): Member {
        identities.findByProviderAndProviderSubject(command.provider, command.providerSubject)?.let {
            return activeMember(it.memberId)
        }
        // 제공자 닉네임이 이미 있으면 숫자를 붙이고, 그래도 겹치거나 쓸 수 없으면 기본 닉네임(회원xxxxxx)
        val nickname = nicknames.freeOrSuffixed(Nickname.orNull(command.nicknameFromProvider))
        val member = members.save(Member.join(command.provider, nickname))
        identities.save(MemberIdentity.link(member.id, command.provider, command.providerSubject))
        return member
    }

    @Transactional(readOnly = true)
    override fun get(memberId: String): Member = activeMember(memberId)

    override fun rename(memberId: String, nickname: String): Member {
        val member = activeMember(memberId)
        val validated = Nickname.validated(nickname)
        if (!nicknames.isFree(validated, memberId)) throw MemberException.NicknameTaken()
        return member.apply { rename(validated) }
    }

    @Transactional(readOnly = true)
    override fun check(nickname: String, memberId: String?): NicknameCheck {
        val validated = runCatching { Nickname.validated(nickname) }
            .getOrElse { return NicknameCheck(valid = false, available = false, reason = it.message) }
        val free = nicknames.isFree(validated, memberId)
        return NicknameCheck(valid = true, available = free, reason = if (free) null else "이미 쓰고 있는 닉네임입니다")
    }

    /** 탈퇴: 닉네임·프로필 사진을 지우고 로그인 방법(간편 로그인 연결, 이메일·비밀번호)을 모두 지운다. 카카오 쪽 앱 연결도 끊는다 */
    override fun withdraw(memberId: String) {
        val member = activeMember(memberId)
        val avatar = member.avatarPath
        member.withdraw()
        avatar?.let(avatarStorage::delete)  // 프로필 사진도 남기지 않는다
        identities.findByMemberId(memberId).forEach {
            identities.delete(it)
            socialUnlink.unlink(it.provider, it.providerSubject)
        }
        credentials.findById(memberId)?.let(credentials::delete)
    }

    override fun link(memberId: String, anonymousId: String): Boolean {
        activeMember(memberId)
        // 이미 누군가에게 연결된 가명 ID는 그대로 둔다 (공용 PC에서 다른 회원이 로그인해도 기록을 빼앗지 않음)
        if (anonymousLinks.findById(anonymousId) != null) return false
        anonymousLinks.save(AnonymousLink.link(anonymousId, memberId))
        return true
    }

    @Transactional(readOnly = true)
    override fun activeNicknames(memberIds: Collection<String>): Map<String, String> {
        if (memberIds.isEmpty()) return emptyMap()
        return members.findAllByIdIn(memberIds.toSet()).filter { it.isActive() }.associate { it.id to it.nickname }
    }

    private fun activeMember(memberId: String): Member {
        val member = members.findById(memberId) ?: throw MemberException.NotFound(memberId)
        if (!member.isActive()) throw MemberException.Withdrawn(memberId)
        return member
    }
}
