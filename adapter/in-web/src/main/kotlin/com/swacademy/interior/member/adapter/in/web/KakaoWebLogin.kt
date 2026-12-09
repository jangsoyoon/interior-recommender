package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.domain.AuthProvider
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.body
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Duration

/**
 * 웹 카카오 로그인 (인가 코드 방식).
 *
 * 1) 화면이 authorizeUrl 로 받은 주소로 이동 → 카카오 로그인·동의
 * 2) 카카오가 redirectUri?code=...&state=... 로 돌려보냄 → 화면이 state 를 확인하고 code 를 서버로
 * 3) 서버가 REST API 키(+시크릿)로 code 를 액세스 토큰으로 바꾼다 → 이후는 앱 로그인과 같다 (KakaoTokenVerifier)
 *
 * 시크릿은 서버에만 있고 화면에는 나가지 않는다. 액세스 토큰도 화면을 거치지 않는다.
 * 돌아올 주소는 설정한 것만 받는다 (다른 사이트로 code 를 빼돌리는 요청을 막는다. 카카오도 콘솔 등록 주소만 받는다).
 */
@Component
class KakaoWebLogin(
    private val properties: AppLoginProperties,
) {
    private val client = RestClient.builder()
        .baseUrl(KAUTH)
        .requestFactory(SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(Duration.ofSeconds(3))
            setReadTimeout(Duration.ofSeconds(5))
        })
        .build()

    fun enabled(): Boolean = !properties.kakaoRestApiKey.isNullOrBlank() && properties.kakaoWebRedirectUris.isNotEmpty()

    /** @param forceLogin 브라우저에 카카오 로그인이 남아 있어도 아이디 입력부터 (다른 계정으로 로그인, 공용 PC) */
    fun authorizeUrl(redirectUri: String, state: String, forceLogin: Boolean = false): String {
        val key = restApiKey()
        checkRedirect(redirectUri)
        return buildAuthorizeUrl(key, redirectUri, state, forceLogin)
    }

    /** 카카오 계정 로그아웃 주소. 카카오가 브라우저의 카카오 로그인을 끊고 redirectUri 로 돌려보낸다 */
    fun logoutUrl(redirectUri: String): String {
        val key = restApiKey()
        if (redirectUri !in properties.kakaoWebLogoutRedirectUris) throw AppLoginException.RedirectNotAllowed(redirectUri)
        fun enc(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8)
        return "$KAUTH/oauth/logout?client_id=${enc(key)}&logout_redirect_uri=${enc(redirectUri)}"
    }

    /** @return 카카오 액세스 토큰 */
    fun exchange(code: String, redirectUri: String): String {
        val key = restApiKey()
        checkRedirect(redirectUri)
        val form = LinkedMultiValueMap<String, String>().apply {
            add("grant_type", "authorization_code")
            add("client_id", key)
            add("redirect_uri", redirectUri)
            add("code", code)
            properties.kakaoClientSecret?.takeIf { it.isNotBlank() }?.let { add("client_secret", it) }
        }
        val body = try {
            client.post().uri("/oauth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body<Map<String, Any?>>()
        } catch (e: HttpClientErrorException) {
            // 만료·재사용된 code(KOE320), 시크릿 불일치(KOE010) 등. 카카오 장애(5xx)는 그대로 500
            throw AppLoginException.InvalidToken(AuthProvider.KAKAO, "인가 코드 교환 실패 ${e.statusCode.value()}")
        }
        return body?.get("access_token")?.toString()
            ?: throw AppLoginException.InvalidToken(AuthProvider.KAKAO, "토큰 응답에 access_token 없음")
    }

    private fun restApiKey(): String {
        if (!enabled()) throw AppLoginException.ProviderDisabled(AuthProvider.KAKAO)
        return properties.kakaoRestApiKey!!
    }

    private fun checkRedirect(redirectUri: String) {
        if (redirectUri !in properties.kakaoWebRedirectUris) throw AppLoginException.RedirectNotAllowed(redirectUri)
    }

    companion object {
        const val KAUTH = "https://kauth.kakao.com"

        /** 화면이 만드는 임의 값. 주소에 그대로 붙으므로 글자를 제한한다 */
        private val STATE = Regex("^[A-Za-z0-9_-]{16,128}$")

        fun buildAuthorizeUrl(restApiKey: String, redirectUri: String, state: String, forceLogin: Boolean = false): String {
            require(STATE.matches(state)) { "state 는 영문·숫자·_- 16~128자" }
            fun enc(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8)
            return "$KAUTH/oauth/authorize?response_type=code" +
                "&client_id=${enc(restApiKey)}&redirect_uri=${enc(redirectUri)}&state=${enc(state)}" +
                if (forceLogin) "&prompt=login" else ""
        }
    }
}
