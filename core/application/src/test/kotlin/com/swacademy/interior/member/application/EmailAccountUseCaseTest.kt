package com.swacademy.interior.member.application

import com.swacademy.interior.member.application.fake.NoAvatarStorage
import com.swacademy.interior.member.application.fake.FakeAnonymousLinkRepository
import com.swacademy.interior.member.application.fake.FakeCredentialRepository
import com.swacademy.interior.member.application.fake.FakeHasher
import com.swacademy.interior.member.application.fake.FakeIdentityRepository
import com.swacademy.interior.member.application.fake.FakeMail
import com.swacademy.interior.member.application.fake.FakeMemberRepository
import com.swacademy.interior.member.application.fake.FakeSocialUnlink
import com.swacademy.interior.member.application.fake.FakeVerificationRepository
import com.swacademy.interior.member.application.port.`in`.AddEmailCommand
import com.swacademy.interior.member.application.port.`in`.DemoMemberCommand
import com.swacademy.interior.member.application.port.`in`.DemoMemberUseCase
import com.swacademy.interior.member.application.port.`in`.EmailAccountUseCase
import com.swacademy.interior.member.application.port.`in`.EmailSignUpCommand
import com.swacademy.interior.member.application.port.`in`.EmailVerificationUseCase
import com.swacademy.interior.member.application.port.`in`.LoginMethodUseCase
import com.swacademy.interior.member.application.port.`in`.ManageMemberUseCase
import com.swacademy.interior.member.application.port.`in`.PasswordResetCommand
import com.swacademy.interior.member.application.port.`in`.SignInCommand
import com.swacademy.interior.member.application.port.`in`.SignInUseCase
import com.swacademy.interior.member.application.service.EmailAccountService
import com.swacademy.interior.member.application.service.MemberService
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import com.swacademy.interior.member.domain.VerificationPurpose
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 이메일 가입·로그인·재설정, 로그인 방법 연결. 인터페이스 기준으로만 테스트한다. */
class EmailAccountUseCaseTest {

    private val members = FakeMemberRepository()
    private val identities = FakeIdentityRepository()
    private val credentials = FakeCredentialRepository()
    private val verifications = FakeVerificationRepository()
    private val mail = FakeMail()
    private val socialUnlink = FakeSocialUnlink()

    private val emailService = EmailAccountService(members, identities, credentials, verifications, FakeHasher(), mail, socialUnlink)
    private val memberService = MemberService(members, FakeAnonymousLinkRepository(), identities, credentials, socialUnlink, NoAvatarStorage)

    private val verification: EmailVerificationUseCase = emailService
    private val accounts: EmailAccountUseCase = emailService
    private val methods: LoginMethodUseCase = emailService
    private val demo: DemoMemberUseCase = emailService
    private val social: SignInUseCase = memberService
    private val manage: ManageMemberUseCase = memberService

    private val email = "Chi@Example.com"
    private val password = "roomate1"

    /** 코드 요청 → 메일로 받은 코드 확인 → verificationId */
    private fun verified(address: String = email, purpose: VerificationPurpose = VerificationPurpose.SIGN_UP): String {
        verification.requestCode(address, purpose)
        return verification.verifyCode(address, purpose, mail.lastCode())
    }

    private fun signUp(address: String = email, nickname: String = "오트밀하우스"): Member =
        accounts.signUp(EmailSignUpCommand(verified(address), address, password, nickname))

    // ── 가입 ──

    @Test
    fun `메일로 받은 코드를 확인하면 가입하고, 이메일과 비밀번호로 로그인한다`() {
        val member = signUp()

        assertThat(member.nickname).isEqualTo("오트밀하우스")
        assertThat(mail.sent.single().first).isEqualTo("chi@example.com")
        assertThat(accounts.signIn("  CHI@example.com", password).id).isEqualTo(member.id)
        assertThat(methods.loginMethods(member.id).email).isEqualTo("chi@example.com")
    }

    @Test
    fun `인증하지 않았거나 이미 쓴 인증으로는 가입할 수 없다`() {
        verification.requestCode(email, VerificationPurpose.SIGN_UP)
        val unverified = verifications.saved.single().id
        assertThatThrownBy { accounts.signUp(EmailSignUpCommand(unverified, email, password, "오트밀하우스")) }
            .isInstanceOf(MemberException.VerificationFailed::class.java)

        val id = verification.verifyCode(email, VerificationPurpose.SIGN_UP, mail.lastCode())
        accounts.signUp(EmailSignUpCommand(id, email, password, "오트밀하우스"))
        assertThatThrownBy { accounts.signUp(EmailSignUpCommand(id, "other@example.com", password, "다른사람")) }
            .isInstanceOf(MemberException.VerificationFailed::class.java)
    }

    @Test
    fun `이미 가입된 이메일로는 코드를 받을 수 없다`() {
        signUp()
        verifications.ageAll()

        assertThatThrownBy { verification.requestCode("chi@example.com", VerificationPurpose.SIGN_UP) }
            .isInstanceOf(MemberException.EmailAlreadyUsed::class.java)
    }

    @Test
    fun `코드는 1분에 한 번만 다시 받을 수 있다`() {
        verification.requestCode(email, VerificationPurpose.SIGN_UP)

        assertThatThrownBy { verification.requestCode(email, VerificationPurpose.SIGN_UP) }
            .isInstanceOf(MemberException.VerificationTooFrequent::class.java)
    }

    @Test
    fun `코드를 5번 틀리면 맞는 코드도 받지 않는다`() {
        verification.requestCode(email, VerificationPurpose.SIGN_UP)
        repeat(5) {
            assertThatThrownBy { verification.verifyCode(email, VerificationPurpose.SIGN_UP, "000000") }
                .isInstanceOf(MemberException.VerificationFailed::class.java)
        }
        // 실제 코드가 000000 일 수도 있으므로 메일로 받은 코드로 마지막 확인
        assertThatThrownBy { verification.verifyCode(email, VerificationPurpose.SIGN_UP, mail.lastCode()) }
            .isInstanceOf(MemberException.VerificationFailed::class.java)
    }

    @Test
    fun `다른 회원이 쓰는 닉네임으로는 이메일 가입을 할 수 없다`() {
        social.signIn(SignInCommand(AuthProvider.KAKAO, "kakao-1", "오트밀하우스"))

        assertThatThrownBy { signUp(nickname = "오트밀하우스") }.isInstanceOf(MemberException.NicknameTaken::class.java)
    }

    @Test
    fun `약한 비밀번호로는 가입할 수 없다`() {
        assertThatThrownBy { accounts.signUp(EmailSignUpCommand(verified(), email, "12345678", "오트밀하우스")) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    // ── 로그인 ──

    @Test
    fun `없는 이메일과 틀린 비밀번호는 같은 오류다`() {
        signUp()

        assertThatThrownBy { accounts.signIn("nobody@example.com", password) }
            .isInstanceOf(MemberException.InvalidCredentials::class.java)
        assertThatThrownBy { accounts.signIn(email, "wrong-pass1") }
            .isInstanceOf(MemberException.InvalidCredentials::class.java)
    }

    @Test
    fun `5번 연속 틀리면 맞는 비밀번호로도 잠시 로그인할 수 없다`() {
        signUp()
        repeat(4) {
            assertThatThrownBy { accounts.signIn(email, "wrong-pass1") }.isInstanceOf(MemberException.InvalidCredentials::class.java)
        }
        assertThatThrownBy { accounts.signIn(email, "wrong-pass1") }.isInstanceOf(MemberException.AccountLocked::class.java)

        assertThatThrownBy { accounts.signIn(email, password) }.isInstanceOf(MemberException.AccountLocked::class.java)
    }

    // ── 비밀번호 재설정 ──

    @Test
    fun `메일 인증으로 비밀번호를 바꾸면 새 비밀번호로만 로그인되고 잠금도 풀린다`() {
        val member = signUp()
        repeat(5) { runCatching { accounts.signIn(email, "wrong-pass1") } }

        val id = verified(purpose = VerificationPurpose.PASSWORD_RESET)
        accounts.resetPassword(PasswordResetCommand(id, email, "newpass99"))

        assertThat(accounts.signIn(email, "newpass99").id).isEqualTo(member.id)
        assertThatThrownBy { accounts.signIn(email, password) }.isInstanceOf(MemberException.InvalidCredentials::class.java)
    }

    @Test
    fun `가입하지 않은 이메일로 재설정을 요청하면 메일을 보내지 않고 조용히 끝난다`() {
        verification.requestCode("nobody@example.com", VerificationPurpose.PASSWORD_RESET)

        assertThat(mail.sent).isEmpty()
    }

    // ── 로그인 방법 연결 ──

    @Test
    fun `이메일 회원이 카카오를 연결하면 카카오로 로그인해도 같은 회원이다`() {
        val member = signUp()

        methods.linkSocial(member.id, AuthProvider.KAKAO, "kakao-1")

        assertThat(social.signIn(SignInCommand(AuthProvider.KAKAO, "kakao-1", "카카오이름")).id).isEqualTo(member.id)
        assertThat(methods.loginMethods(member.id).socialProviders).containsExactly(AuthProvider.KAKAO)
    }

    @Test
    fun `다른 회원이 쓰는 카카오는 연결할 수 없고, 같은 제공자는 하나만 연결된다`() {
        val other = social.signIn(SignInCommand(AuthProvider.KAKAO, "kakao-1", "친구"))
        val me = signUp()

        assertThatThrownBy { methods.linkSocial(me.id, AuthProvider.KAKAO, "kakao-1") }
            .isInstanceOf(MemberException.IdentityInUse::class.java)
        methods.linkSocial(me.id, AuthProvider.KAKAO, "kakao-2")
        assertThatThrownBy { methods.linkSocial(me.id, AuthProvider.KAKAO, "kakao-3") }
            .isInstanceOf(MemberException.AlreadyLinked::class.java)
        assertThat(manage.get(other.id).nickname).isEqualTo("친구")
    }

    @Test
    fun `다른 회원에 연결된 구글을 옮기면, 들어갈 방법이 없어진 그 회원은 탈퇴 처리된다`() {
        val old = social.signIn(SignInCommand(AuthProvider.GOOGLE, "google-1", "예전계정"))
        val me = signUp()

        val conflict = runCatching { methods.linkSocial(me.id, AuthProvider.GOOGLE, "google-1") }.exceptionOrNull()
        assertThat(conflict).isInstanceOf(MemberException.IdentityInUse::class.java)
        assertThat((conflict as MemberException.IdentityInUse).otherNickname).isEqualTo("예전계정")
        assertThat(conflict.otherKeepsAccount).isFalse()

        methods.linkSocial(me.id, AuthProvider.GOOGLE, "google-1", takeOver = true)

        assertThat(socialUnlink.unlinked).isEmpty() // 옮기기는 연결을 끊지 않는다
        assertThat(social.signIn(SignInCommand(AuthProvider.GOOGLE, "google-1", null)).id).isEqualTo(me.id)
        assertThatThrownBy { manage.get(old.id) }.isInstanceOf(MemberException.Withdrawn::class.java)
    }

    @Test
    fun `옮겨도 그 회원에게 다른 로그인 방법이 남으면 그 회원은 그대로 둔다`() {
        val old = social.signIn(SignInCommand(AuthProvider.GOOGLE, "google-1", "예전계정"))
        methods.linkSocial(old.id, AuthProvider.KAKAO, "kakao-9")
        val me = signUp()

        methods.linkSocial(me.id, AuthProvider.GOOGLE, "google-1", takeOver = true)

        assertThat(manage.get(old.id).isActive()).isTrue()
        assertThat(methods.loginMethods(old.id).socialProviders).containsExactly(AuthProvider.KAKAO)
    }

    @Test
    fun `카카오로 가입한 회원이 이메일 로그인을 추가할 수 있다`() {
        val member = social.signIn(SignInCommand(AuthProvider.KAKAO, "kakao-1", "카카오이름"))

        methods.addEmail(member.id, AddEmailCommand(verified(), email, password))

        assertThat(accounts.signIn(email, password).id).isEqualTo(member.id)
    }

    @Test
    fun `마지막 남은 로그인 방법은 끊을 수 없다`() {
        val member = social.signIn(SignInCommand(AuthProvider.KAKAO, "kakao-1", "카카오이름"))

        assertThatThrownBy { methods.unlinkSocial(member.id, AuthProvider.KAKAO) }
            .isInstanceOf(MemberException.LastLoginMethod::class.java)

        methods.addEmail(member.id, AddEmailCommand(verified(), email, password))
        methods.unlinkSocial(member.id, AuthProvider.KAKAO)

        assertThat(methods.loginMethods(member.id).socialProviders).isEmpty()
        assertThat(socialUnlink.unlinked).containsExactly(AuthProvider.KAKAO to "kakao-1") // 카카오 쪽 연결도 끊었다
        // 끊은 카카오로 다시 로그인하면 새 회원
        assertThat(social.signIn(SignInCommand(AuthProvider.KAKAO, "kakao-1", null)).id).isNotEqualTo(member.id)
    }

    @Test
    fun `탈퇴하면 이메일과 연결이 모두 지워져 같은 이메일로 다시 가입할 수 있다`() {
        val member = signUp()
        methods.linkSocial(member.id, AuthProvider.GOOGLE, "google-1")

        manage.withdraw(member.id)
        verifications.ageAll()
        assertThat(socialUnlink.unlinked).containsExactly(AuthProvider.GOOGLE to "google-1") // 구글은 어댑터가 건너뛴다

        assertThatThrownBy { accounts.signIn(email, password) }.isInstanceOf(MemberException.InvalidCredentials::class.java)
        assertThat(signUp(nickname = "다시가입").id).isNotEqualTo(member.id)
    }

    @Test
    fun `시연 회원은 인증 없이 만들어지고, 보통 이메일 회원처럼 로그인한다`() {
        val created = demo.register(DemoMemberCommand("AFSKPY37@roomate.test", "Demo1234pw", "포근한소파12"))

        assertThat(accounts.signIn("afskpy37@roomate.test", "Demo1234pw").id).isEqualTo(created.id)
        assertThat(created.joinedVia).isEqualTo(AuthProvider.EMAIL)
        assertThat(created.nickname).isEqualTo("포근한소파12")
        assertThat(mail.sent).isEmpty()
    }

    @Test
    fun `같은 이메일로 다시 등록하면 그 회원 그대로이고 비밀번호도 바뀌지 않는다`() {
        val first = demo.register(DemoMemberCommand("seed@roomate.test", "Demo1234pw", "시연회원"))
        val again = demo.register(DemoMemberCommand("seed@roomate.test", "Other5678pw", "다른이름"))

        assertThat(again.id).isEqualTo(first.id)
        assertThat(accounts.signIn("seed@roomate.test", "Demo1234pw").id).isEqualTo(first.id)
    }

    @Test
    fun `시연 회원도 비밀번호 규칙을 지키고, 닉네임이 겹치면 숫자를 붙인다`() {
        demo.register(DemoMemberCommand("a@roomate.test", "Demo1234pw", "시연회원"))

        val second = demo.register(DemoMemberCommand("b@roomate.test", "Demo1234pw", "시연회원"))

        assertThat(second.nickname).startsWith("시연회원").hasSize(8)
        assertThatThrownBy { demo.register(DemoMemberCommand("c@roomate.test", "short", "세번째")) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
