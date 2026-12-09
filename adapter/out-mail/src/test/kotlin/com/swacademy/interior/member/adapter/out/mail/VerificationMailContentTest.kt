package com.swacademy.interior.member.adapter.out.mail

import com.swacademy.interior.member.domain.VerificationPurpose
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class VerificationMailContentTest {

    @Test
    fun `목적마다 제목이 다르고 본문에 코드가 들어간다`() {
        val signUp = VerificationMailContent.of("123456", VerificationPurpose.SIGN_UP)
        val reset = VerificationMailContent.of("654321", VerificationPurpose.PASSWORD_RESET)

        assertThat(signUp.subject).contains("인증")
        assertThat(reset.subject).contains("비밀번호")
        assertThat(signUp.text).contains("123456")
        assertThat(reset.html).contains("654321")
    }
}
