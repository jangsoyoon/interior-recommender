package com.swacademy.interior.member.application

import com.swacademy.interior.member.application.port.`in`.LinkAnonymousHistoryUseCase
import com.swacademy.interior.member.application.port.`in`.ManageMemberUseCase
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.member.application.port.`in`.SignInCommand
import com.swacademy.interior.member.application.port.`in`.SignInUseCase
import com.swacademy.interior.member.application.port.out.AnonymousLinkRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.application.service.MemberService
import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 회원 UseCase. 인터페이스 기준으로만 테스트한다. */
class MemberUseCaseTest {

    private val members = FakeMemberRepository()
    private val links = FakeAnonymousLinkRepository()
    private val service = MemberService(members, links)
    private val signIn: SignInUseCase = service
    private val manage: ManageMemberUseCase = service
    private val linker: LinkAnonymousHistoryUseCase = service

    private fun kakao(subject: String = "12345", nickname: String? = "나무결집") =
        SignInCommand(AuthProvider.KAKAO, subject, nickname)

    @Test
    fun `처음 로그인하면 가입하고, 다시 로그인하면 같은 회원이다`() {
        val first = signIn.signIn(kakao())
        val second = signIn.signIn(kakao(nickname = "바뀐카카오이름"))

        assertThat(second.id).isEqualTo(first.id)
        assertThat(second.nickname).isEqualTo("나무결집")  // 제공자 닉네임이 바뀌어도 우리 닉네임은 그대로
        assertThat(members.saved).hasSize(1)
    }

    @Test
    fun `같은 번호라도 제공자가 다르면 다른 회원이다`() {
        val kakao = signIn.signIn(kakao(subject = "same"))
        val google = signIn.signIn(SignInCommand(AuthProvider.GOOGLE, "same", "구글이름"))

        assertThat(google.id).isNotEqualTo(kakao.id)
    }

    @Test
    fun `탈퇴한 뒤 같은 계정으로 다시 로그인하면 새 회원이 된다`() {
        val old = signIn.signIn(kakao())
        manage.withdraw(old.id)

        val again = signIn.signIn(kakao())

        assertThat(again.id).isNotEqualTo(old.id)
        assertThatThrownBy { manage.get(old.id) }.isInstanceOf(MemberException.Withdrawn::class.java)
    }

    @Test
    fun `닉네임을 바꾼다`() {
        val member = signIn.signIn(kakao())

        assertThat(manage.rename(member.id, "오트밀하우스").nickname).isEqualTo("오트밀하우스")
    }

    @Test
    fun `없는 회원은 NotFound`() {
        assertThatThrownBy { manage.get("nope") }.isInstanceOf(MemberException.NotFound::class.java)
    }

    @Test
    fun `가명 ID는 한 번만 연결되고 다른 회원이 빼앗지 못한다`() {
        val a = signIn.signIn(kakao(subject = "a"))
        val b = signIn.signIn(kakao(subject = "b"))

        assertThat(linker.link(a.id, "u_3f2a9c1b-4d5e")).isTrue()
        assertThat(linker.link(a.id, "u_3f2a9c1b-4d5e")).isFalse()
        assertThat(linker.link(b.id, "u_3f2a9c1b-4d5e")).isFalse()
        assertThat(links.saved.getValue("u_3f2a9c1b-4d5e").belongsTo(a.id)).isTrue()
    }

    @Test
    fun `탈퇴한 회원에게는 연결하지 않는다`() {
        val member = signIn.signIn(kakao())
        manage.withdraw(member.id)

        assertThatThrownBy { linker.link(member.id, "u_3f2a9c1b-4d5e") }
            .isInstanceOf(MemberException.Withdrawn::class.java)
    }

    @Test
    fun `닉네임은 활동 중인 회원 것만 돌려준다`() {
        val active = signIn.signIn(kakao(subject = "a", nickname = "나무결집"))
        val gone = signIn.signIn(kakao(subject = "b", nickname = "떠난회원"))
        manage.withdraw(gone.id)
        val directory: MemberDirectoryUseCase = service

        assertThat(directory.activeNicknames(listOf(active.id, gone.id, "nope"))).containsExactlyEntriesOf(mapOf(active.id to "나무결집"))
        assertThat(directory.activeNicknames(emptyList())).isEmpty()
    }
}

private class FakeMemberRepository : MemberRepository {
    val saved = linkedMapOf<String, Member>()

    override fun save(member: Member): Member = member.also { saved[it.id] = it }

    override fun findById(id: String): Member? = saved[id]

    override fun findByProviderAndProviderSubject(provider: AuthProvider, providerSubject: String): Member? =
        saved.values.firstOrNull { it.provider == provider && it.providerSubject == providerSubject }

    override fun findAllByIdIn(ids: Collection<String>): List<Member> = saved.values.filter { it.id in ids }
}

private class FakeAnonymousLinkRepository : AnonymousLinkRepository {
    val saved = linkedMapOf<String, AnonymousLink>()

    override fun save(link: AnonymousLink): AnonymousLink = link.also { saved[it.anonymousId] = it }

    override fun findById(anonymousId: String): AnonymousLink? = saved[anonymousId]
}
