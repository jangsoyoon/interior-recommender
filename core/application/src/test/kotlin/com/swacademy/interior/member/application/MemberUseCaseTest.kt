package com.swacademy.interior.member.application

import com.swacademy.interior.member.application.fake.NoAvatarStorage
import com.swacademy.interior.member.application.port.`in`.LinkAnonymousHistoryUseCase
import com.swacademy.interior.member.application.port.`in`.ManageMemberUseCase
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.member.application.port.`in`.NicknameCheckUseCase
import com.swacademy.interior.member.application.port.`in`.SignInCommand
import com.swacademy.interior.member.application.port.`in`.SignInUseCase
import com.swacademy.interior.member.application.fake.FakeAnonymousLinkRepository
import com.swacademy.interior.member.application.fake.FakeCredentialRepository
import com.swacademy.interior.member.application.fake.FakeIdentityRepository
import com.swacademy.interior.member.application.fake.FakeMemberRepository
import com.swacademy.interior.member.application.fake.FakeSocialUnlink
import com.swacademy.interior.member.application.service.MemberService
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
    private val identities = FakeIdentityRepository()
    private val credentials = FakeCredentialRepository()
    private val socialUnlink = FakeSocialUnlink()
    private val service = MemberService(members, links, identities, credentials, socialUnlink, NoAvatarStorage)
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
        assertThat(identities.findByMemberId(old.id)).isEmpty()
        assertThat(socialUnlink.unlinked).containsExactly(AuthProvider.KAKAO to "12345")
        assertThatThrownBy { manage.get(old.id) }.isInstanceOf(MemberException.Withdrawn::class.java)
    }

    @Test
    fun `닉네임을 바꾼다`() {
        val member = signIn.signIn(kakao())

        assertThat(manage.rename(member.id, "오트밀하우스").nickname).isEqualTo("오트밀하우스")
    }

    @Test
    fun `다른 회원이 쓰는 닉네임으로는 바꿀 수 없다 (대소문자 구분 없이), 자기 닉네임은 괜찮다`() {
        val wood = signIn.signIn(kakao(subject = "a", nickname = "WoodHouse"))
        val me = signIn.signIn(kakao(subject = "b", nickname = "오트밀하우스"))

        assertThatThrownBy { manage.rename(me.id, "woodhouse") }.isInstanceOf(MemberException.NicknameTaken::class.java)
        assertThat(manage.rename(wood.id, "woodhouse").nickname).isEqualTo("woodhouse")
    }

    @Test
    fun `간편 로그인 닉네임이 이미 있으면 숫자를 붙여 가입한다`() {
        val first = signIn.signIn(kakao(subject = "a", nickname = "나무결집"))
        val second = signIn.signIn(kakao(subject = "b", nickname = "나무결집"))

        assertThat(first.nickname).isEqualTo("나무결집")
        assertThat(second.nickname).startsWith("나무결집").hasSize("나무결집".length + 4)
    }

    @Test
    fun `탈퇴한 회원의 닉네임은 다시 쓸 수 있다`() {
        val gone = signIn.signIn(kakao(subject = "a", nickname = "나무결집"))
        manage.withdraw(gone.id)

        assertThat(signIn.signIn(kakao(subject = "b", nickname = "나무결집")).nickname).isEqualTo("나무결집")
    }

    @Test
    fun `닉네임 확인은 규칙 위반 이유와 사용 가능 여부를 알려 준다`() {
        val wood = signIn.signIn(kakao(subject = "a", nickname = "나무결집"))
        val check: NicknameCheckUseCase = service

        assertThat(check.check("!!", null).valid).isFalse()
        assertThat(check.check("나무결집", null).available).isFalse()
        assertThat(check.check("나무결집", wood.id).available).isTrue()
        assertThat(check.check("세이지룸", null).available).isTrue()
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
