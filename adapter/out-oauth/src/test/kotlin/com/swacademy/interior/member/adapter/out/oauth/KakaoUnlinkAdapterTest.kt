package com.swacademy.interior.member.adapter.out.oauth

import com.swacademy.interior.member.domain.AuthProvider
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.Test

class KakaoUnlinkAdapterTest {

    @Test
    fun `어드민 키로 끊을 때는 회원 번호를 user_id 로 지정한다`() {
        val form = KakaoUnlinkAdapter.unlinkForm("12345")

        assertThat(form.getFirst("target_id_type")).isEqualTo("user_id")
        assertThat(form.getFirst("target_id")).isEqualTo("12345")
    }

    @Test
    fun `키가 없거나 카카오가 아니면 아무것도 하지 않는다`() {
        val adapter = KakaoUnlinkAdapter(KakaoAdminProperties(adminKey = ""))

        assertThatCode {
            adapter.unlink(AuthProvider.KAKAO, "12345")
            adapter.unlink(AuthProvider.GOOGLE, "sub-1")
        }.doesNotThrowAnyException()
    }
}
