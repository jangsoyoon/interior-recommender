package com.swacademy.interior.common.web

import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

/**
 * 다른 주소에서 뜬 화면(Flutter 웹 개발 서버 localhost:다른포트)이 API를 부를 수 있게 허용할 출처.
 * 비우면(기본) 아무 출처도 허용하지 않는다. 휴대폰 앱은 브라우저가 아니라서 이 설정과 상관없다.
 * 로컬에서는 devlogin 프로필(application-devlogin.yml)이 localhost 를 허용한다.
 */
@ConfigurationProperties(prefix = "interior.cors")
data class CorsProperties(
    val allowedOriginPatterns: List<String> = emptyList(),
)

@Configuration
@EnableConfigurationProperties(CorsProperties::class)
class CorsConfig {
    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun corsConfigurationSource(properties: CorsProperties): CorsConfigurationSource {
        val source = UrlBasedCorsConfigurationSource()
        val origins = properties.allowedOriginPatterns.filter { it.isNotBlank() }
        if (origins.isEmpty()) return source

        val config = CorsConfiguration().apply {
            allowedOriginPatterns = origins
            allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
            allowedHeaders = listOf("Content-Type", HeaderOrCookieSessionIdResolver.HEADER)
            // 앱은 로그인 응답 본문으로도 토큰을 받지만, 세션 번호가 바뀌면 헤더로 내려오므로 읽을 수 있게 연다
            exposedHeaders = listOf(HeaderOrCookieSessionIdResolver.HEADER)
            allowCredentials = false  // 쿠키는 쓰지 않는다 (헤더 세션)
            maxAge = 3600
        }
        source.registerCorsConfiguration("/api/**", config)
        log.warn("CORS 허용 출처: {} (개발용. 운영에서는 비워 두세요)", origins)
        return source
    }
}
