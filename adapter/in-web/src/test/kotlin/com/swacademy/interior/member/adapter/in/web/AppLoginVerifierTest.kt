package com.swacademy.interior.member.adapter.`in`.web

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.security.oauth2.jwt.Jwt
import java.time.Instant

/** 제공자 토큰 확인 규칙 (네트워크 없이 확인할 수 있는 부분) */
class AppLoginVerifierTest {

    // ── 카카오: 우리 앱에서 발급된 토큰인지 ──

    @Test
    fun `카카오 토큰이 우리 앱 것이면 통과한다`() {
        assertThatCode { KakaoTokenVerifier.checkIssuedFor(mapOf("id" to 42L, "app_id" to 1234), 1234L) }
            .doesNotThrowAnyException()
    }

    @Test
    fun `다른 앱에서 발급된 카카오 토큰은 거절한다`() {
        assertThatThrownBy { KakaoTokenVerifier.checkIssuedFor(mapOf("id" to 42L, "app_id" to 9999), 1234L) }
            .isInstanceOf(AppLoginException.InvalidToken::class.java)
    }

    @Test
    fun `설정이 없으면 카카오 앱 로그인은 꺼진다`() {
        val verifier = KakaoTokenVerifier(AppLoginProperties())

        assertThat(verifier.enabled()).isFalse()
        assertThatThrownBy { verifier.verify("token") }.isInstanceOf(AppLoginException.ProviderDisabled::class.java)
    }

    // ── 구글: ID 토큰의 발급자·대상·만료 ──

    private val clientId = "web-client.apps.googleusercontent.com"
    private val validator = GoogleIdTokenVerifier.validator(setOf(clientId))

    private fun idToken(
        iss: String = "https://accounts.google.com",
        aud: String = clientId,
        sub: String = "1029384756",
        expiresAt: Instant = Instant.now().plusSeconds(600),
    ): Jwt = Jwt.withTokenValue("token").header("alg", "RS256")
        .issuer(iss).audience(listOf(aud)).subject(sub)
        .issuedAt(expiresAt.minusSeconds(3600)).expiresAt(expiresAt)
        .build()

    @Test
    fun `우리 클라이언트용으로 구글이 발급한 유효한 토큰은 통과한다`() {
        assertThat(validator.validate(idToken()).hasErrors()).isFalse()
        assertThat(validator.validate(idToken(iss = "accounts.google.com")).hasErrors()).isFalse()
    }

    @Test
    fun `다른 앱용 구글 토큰은 거절한다`() {
        assertThat(validator.validate(idToken(aud = "someone-else.apps.googleusercontent.com")).hasErrors()).isTrue()
    }

    @Test
    fun `구글이 아닌 발급자는 거절한다`() {
        assertThat(validator.validate(idToken(iss = "https://evil.example.com")).hasErrors()).isTrue()
    }

    @Test
    fun `만료된 구글 토큰은 거절한다`() {
        assertThat(validator.validate(idToken(expiresAt = Instant.now().minusSeconds(3600))).hasErrors()).isTrue()
    }

    @Test
    fun `설정이 없으면 구글 앱 로그인은 꺼진다`() {
        val verifier = GoogleIdTokenVerifier(AppLoginProperties())

        assertThat(verifier.enabled()).isFalse()
        assertThatThrownBy { verifier.verify("token") }.isInstanceOf(AppLoginException.ProviderDisabled::class.java)
    }
}
