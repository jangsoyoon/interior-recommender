package com.swacademy.interior.member.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Instant

class LoginMethodsTest {

    private val now = Instant.parse("2026-12-09T03:00:00Z")

    @Test
    fun `이메일은 공백을 지우고 소문자로 맞추며, 형식이 아니면 거절한다`() {
        assertThat(Email.normalized("  Chi.Won@Example.COM ")).isEqualTo("chi.won@example.com")
        assertThatThrownBy { Email.normalized("no-at-sign") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { Email.normalized("a@b") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `비밀번호는 8~20자이고 영문과 숫자가 모두 있어야 한다`() {
        assertThatCode { PasswordPolicy.validate("roomate1") }.doesNotThrowAnyException()
        assertThatCode { PasswordPolicy.validate("room!mate#2026") }.doesNotThrowAnyException()
        assertThatThrownBy { PasswordPolicy.validate("short1") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { PasswordPolicy.validate("a1".repeat(11)) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { PasswordPolicy.validate("onlyletters") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { PasswordPolicy.validate("12345678") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `비밀번호를 5번 연속 틀리면 15분 잠기고, 맞히거나 바꾸면 풀린다`() {
        val credential = PasswordCredential.register("m-1", "a@b.co", "hash", now)

        repeat(4) { credential.recordFailure(now) }
        assertThat(credential.isLocked(now)).isFalse()

        credential.recordFailure(now)
        assertThat(credential.isLocked(now)).isTrue()
        assertThat(credential.isLocked(now.plus(PasswordCredential.LOCK_DURATION))).isFalse()

        credential.changePassword("new-hash", now)
        assertThat(credential.isLocked(now)).isFalse()
        assertThat(credential.failedAttempts).isZero()
    }

    @Test
    fun `인증 코드는 10분 안에 5번까지 맞혀 볼 수 있다`() {
        val verification = EmailVerification.issue("a@b.co", VerificationPurpose.SIGN_UP, "code-hash", now)

        repeat(5) { assertThat(verification.attempt(codeMatches = false, now = now)).isFalse() }

        assertThat(verification.attempt(codeMatches = true, now = now)).isFalse() // 시도 초과
        val late = EmailVerification.issue("a@b.co", VerificationPurpose.SIGN_UP, "code-hash", now)
        assertThat(late.attempt(codeMatches = true, now = now.plus(EmailVerification.CODE_TTL))).isFalse() // 만료
    }

    @Test
    fun `인증을 마친 코드는 같은 이메일·목적으로 30분 안에 한 번만 쓸 수 있다`() {
        val verification = EmailVerification.issue("a@b.co", VerificationPurpose.SIGN_UP, "code-hash", now)
        assertThat(verification.attempt(codeMatches = true, now = now)).isTrue()

        assertThat(verification.isReadyToUse("a@b.co", VerificationPurpose.SIGN_UP, now)).isTrue()
        assertThat(verification.isReadyToUse("other@b.co", VerificationPurpose.SIGN_UP, now)).isFalse()
        assertThat(verification.isReadyToUse("a@b.co", VerificationPurpose.PASSWORD_RESET, now)).isFalse()
        assertThat(verification.isReadyToUse("a@b.co", VerificationPurpose.SIGN_UP, now.plus(EmailVerification.USE_WINDOW))).isFalse()

        verification.consume(now)
        assertThat(verification.isReadyToUse("a@b.co", VerificationPurpose.SIGN_UP, now)).isFalse()
    }

    @Test
    fun `이메일은 간편 로그인 연결로 만들 수 없다`() {
        assertThatThrownBy { MemberIdentity.link("m-1", AuthProvider.EMAIL, "x") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
