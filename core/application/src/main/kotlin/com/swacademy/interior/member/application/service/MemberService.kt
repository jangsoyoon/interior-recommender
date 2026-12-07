package com.swacademy.interior.member.application.service

import com.swacademy.interior.member.application.port.`in`.LinkAnonymousHistoryUseCase
import com.swacademy.interior.member.application.port.`in`.ManageMemberUseCase
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.member.application.port.`in`.SignInCommand
import com.swacademy.interior.member.application.port.`in`.SignInUseCase
import com.swacademy.interior.member.application.port.out.AnonymousLinkRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class MemberService(
    private val members: MemberRepository,
    private val anonymousLinks: AnonymousLinkRepository,
) : SignInUseCase, ManageMemberUseCase, LinkAnonymousHistoryUseCase, MemberDirectoryUseCase {

    /**
     * 같은 (제공자, 제공자 번호)는 한 회원. 탈퇴한 회원은 제공자 번호를 지웠으므로 여기서 찾히지 않고 새로 가입된다.
     * 처음 로그인이 동시에 두 번 오면 DB의 (provider, provider_subject) 유일 제약이 두 번째를 막는다.
     */
    override fun signIn(command: SignInCommand): Member =
        members.findByProviderAndProviderSubject(command.provider, command.providerSubject)
            ?: members.save(Member.join(command.provider, command.providerSubject, command.nicknameFromProvider))

    @Transactional(readOnly = true)
    override fun get(memberId: String): Member = activeMember(memberId)

    override fun rename(memberId: String, nickname: String): Member =
        activeMember(memberId).apply { rename(nickname) }

    override fun withdraw(memberId: String) {
        activeMember(memberId).withdraw()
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
