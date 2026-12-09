package com.swacademy.interior.member.adapter.`in`.web

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 웹 카카오 로그인: 네트워크 없이 확인할 수 있는 규칙 (주소 만들기, 돌아올 주소 제한) */
class KakaoWebLoginTest {

    private val redirect = "http://localhost:7357/"
    private val state = "s7Kp2xQ9mWv4ZbN1"

    private fun login(
        key: String? = "rest-key",
        redirects: List<String> = listOf(redirect),
    ) = KakaoWebLogin(AppLoginProperties(kakaoRestApiKey = key, kakaoWebRedirectUris = redirects))

    @Test
    fun `로그인 주소에 키와 돌아올 주소와 state 를 인코딩해 붙인다`() {
        val url = login().authorizeUrl(redirect, state)

        assertThat(url).startsWith("https://kauth.kakao.com/oauth/authorize?response_type=code")
            .contains("client_id=rest-key")
            .contains("redirect_uri=http%3A%2F%2Flocalhost%3A7357%2F")
            .contains("state=$state")
            .doesNotContain("prompt=")
    }

    @Test
    fun `다른 계정으로 로그인하면 카카오가 아이디 입력부터 하게 한다`() {
        assertThat(login().authorizeUrl(redirect, state, forceLogin = true)).endsWith("&prompt=login")
    }

    @Test
    fun `등록하지 않은 돌아올 주소는 거절한다`() {
        assertThatThrownBy { login().authorizeUrl("https://evil.example/", state) }
            .isInstanceOf(AppLoginException.RedirectNotAllowed::class.java)
        assertThatThrownBy { login().exchange("code", "https://evil.example/") }
            .isInstanceOf(AppLoginException.RedirectNotAllowed::class.java)
    }

    @Test
    fun `state 는 짧거나 이상한 글자가 있으면 거절한다`() {
        assertThatThrownBy { login().authorizeUrl(redirect, "short") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { login().authorizeUrl(redirect, "abc&client_id=other0000") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `키나 돌아올 주소가 없으면 웹 카카오 로그인은 꺼진다`() {
        assertThat(login(key = null).enabled()).isFalse()
        assertThat(login(redirects = emptyList()).enabled()).isFalse()
        assertThatThrownBy { login(key = null).authorizeUrl(redirect, state) }
            .isInstanceOf(AppLoginException.ProviderDisabled::class.java)
    }
}
