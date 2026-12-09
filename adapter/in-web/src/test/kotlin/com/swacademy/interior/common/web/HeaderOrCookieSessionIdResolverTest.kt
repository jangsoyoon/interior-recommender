package com.swacademy.interior.common.web

import jakarta.servlet.http.Cookie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse

/** 웹은 쿠키, 앱은 X-Auth-Token 헤더로 세션 번호를 주고받는지 */
class HeaderOrCookieSessionIdResolverTest {

    private val resolver = HeaderOrCookieSessionIdResolver()

    @Test
    fun `헤더가 있으면 헤더의 세션 번호를 쓰고 쿠키는 무시한다`() {
        val request = MockHttpServletRequest("GET", "/api/v1/me").apply {
            addHeader("X-Auth-Token", "app-session")
            setCookies(Cookie("SESSION", "d2ViLXNlc3Npb24="))  // base64("web-session")
        }

        assertThat(resolver.resolveSessionIds(request)).containsExactly("app-session")
    }

    @Test
    fun `헤더가 없으면 쿠키의 세션 번호를 쓴다`() {
        val request = MockHttpServletRequest("GET", "/api/v1/me").apply {
            setCookies(Cookie("SESSION", "d2ViLXNlc3Npb24="))
        }

        assertThat(resolver.resolveSessionIds(request)).containsExactly("web-session")
    }

    @Test
    fun `앱 요청에는 세션 번호를 헤더로 내려보내고 쿠키를 심지 않는다`() {
        val request = MockHttpServletRequest("GET", "/api/v1/me").apply { addHeader("X-Auth-Token", "old") }
        val response = MockHttpServletResponse()

        resolver.setSessionId(request, response, "new-session")

        assertThat(response.getHeader("X-Auth-Token")).isEqualTo("new-session")
        assertThat(response.cookies).isEmpty()
    }

    @Test
    fun `앱 로그인 요청은 아직 헤더가 없어도 앱으로 보고 쿠키를 심지 않는다`() {
        val request = MockHttpServletRequest("POST", "/api/v1/auth/kakao")
        val response = MockHttpServletResponse()

        resolver.setSessionId(request, response, "new-session")

        assertThat(HeaderOrCookieSessionIdResolver.isApp(request)).isTrue()
        assertThat(response.cookies).isEmpty()
    }

    @Test
    fun `웹 요청에는 쿠키로 내려보낸다`() {
        val request = MockHttpServletRequest("GET", "/dev/login")
        val response = MockHttpServletResponse()

        resolver.setSessionId(request, response, "web-session")

        assertThat(response.getHeader("X-Auth-Token")).isNull()
        assertThat(response.getHeader("Set-Cookie")).startsWith("SESSION=")
    }

    @Test
    fun `웹 서비스 로그인은 쿠키로, Flutter 웹 카카오 로그인은 앱처럼 헤더로 준다`() {
        val web = MockHttpServletRequest("POST", "/api/v1/auth/web/kakao")
        val response = MockHttpServletResponse()

        resolver.setSessionId(web, response, "web-session")

        assertThat(HeaderOrCookieSessionIdResolver.isApp(web)).isFalse()
        assertThat(response.getHeader("Set-Cookie")).startsWith("SESSION=")
        assertThat(HeaderOrCookieSessionIdResolver.isApp(MockHttpServletRequest("POST", "/api/v1/auth/kakao/web"))).isTrue()
    }

    @Test
    fun `로그인 방법 조회는 웹도 쓰므로 앱으로 보지 않는다`() {
        assertThat(HeaderOrCookieSessionIdResolver.isApp(MockHttpServletRequest("GET", "/api/v1/auth/providers"))).isFalse()
    }
}
