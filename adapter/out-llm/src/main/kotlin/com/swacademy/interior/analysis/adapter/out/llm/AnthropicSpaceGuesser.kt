package com.swacademy.interior.analysis.adapter.out.llm

import com.swacademy.interior.analysis.application.port.out.SpaceGuessPort
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.assistant.adapter.out.llm.AssistantProperties
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.kotlinModule
import java.time.Duration
import java.util.Base64

/**
 * 사진 한 장으로 공간 종류를 알아본다 (Claude 작은 모델, 이미지 + 한 단어 답).
 * 쇼핑 도우미와 같은 키·작업 공간을 쓰고, 키가 없으면 꺼진 상태 (화면은 미리 고르지 않는다).
 * 실패해도 예외를 올리지 않고 null: 사용자는 그냥 직접 고르면 된다
 */
@Component
class AnthropicSpaceGuesser(
    private val properties: AssistantProperties,
) : SpaceGuessPort {
    private val log = LoggerFactory.getLogger(javaClass)
    private val json = JsonMapper.builder().addModule(kotlinModule()).build()
    private val http = RestClient.builder()
        .baseUrl(properties.baseUrl)
        .requestFactory(SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(Duration.ofSeconds(5))
            setReadTimeout(Duration.ofSeconds(15))
        })
        .build()

    override fun isEnabled(): Boolean = properties.apiKey.isNotBlank()

    override fun guess(image: ByteArray, contentType: String): SpaceType? {
        val body = mapOf(
            "model" to properties.spaceModel,
            "max_tokens" to 10,
            "messages" to listOf(
                mapOf(
                    "role" to "user",
                    "content" to listOf(
                        mapOf(
                            "type" to "image",
                            "source" to mapOf("type" to "base64", "media_type" to contentType, "data" to Base64.getEncoder().encodeToString(image)),
                        ),
                        mapOf("type" to "text", "text" to PROMPT),
                    ),
                )
            ),
        )
        return try {
            val raw = http.post()
                .uri("/v1/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .header("x-api-key", properties.apiKey)
                .header("anthropic-version", API_VERSION)
                .headers { if (properties.workspaceId.isNotBlank()) it.set("anthropic-workspace-id", properties.workspaceId) }
                .body(json.writeValueAsString(body))
                .retrieve()
                .body(String::class.java) ?: return null
            val answer = json.readTree(raw).path("content").firstOrNull { it.path("type").asString() == "text" }
                ?.path("text")?.asString().orEmpty()
            parse(answer).also { log.info("공간 종류 알아보기: 답 '{}' → {}", answer.take(40), it ?: "모름") }
        } catch (e: RestClientException) {
            log.warn("공간 종류 알아보기 실패: {}", e.javaClass.simpleName)
            null
        }
    }

    companion object {
        private const val API_VERSION = "2023-06-01"

        private val PROMPT = """
            What kind of room is in this photo? Answer with exactly one word:
            living (living room, lounge), bedroom (bed, nursery, kids room), dining (dining room, kitchen),
            workspace (study, home office, desk area), other (bathroom, hallway, outdoor, not a room, or unsure).
        """.trimIndent()

        private val WORDS = listOf("living", "bedroom", "dining", "workspace", "other")

        /**
         * 답에서 가장 먼저 나온 공간 낱말을 고른다 ("**Bedroom**", "bedroom." 처럼 꾸며 답해도 읽게).
         * other 이거나 아는 낱말이 없으면 null (미리 고르지 않음)
         */
        fun parse(answer: String): SpaceType? {
            val text = answer.lowercase()
            val word = WORDS.mapNotNull { w -> text.indexOf(w).takeIf { it >= 0 }?.let { it to w } }.minByOrNull { it.first }?.second
            return SpaceType.of(word)?.takeIf { it != SpaceType.OTHER }
        }
    }
}
