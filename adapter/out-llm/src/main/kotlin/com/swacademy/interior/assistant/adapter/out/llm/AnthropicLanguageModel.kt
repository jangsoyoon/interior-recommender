package com.swacademy.interior.assistant.adapter.out.llm

import com.swacademy.interior.assistant.application.port.out.LanguageModelException
import com.swacademy.interior.assistant.application.port.out.LanguageModelPort
import com.swacademy.interior.assistant.application.port.out.LlmBlock
import com.swacademy.interior.assistant.application.port.out.LlmMessage
import com.swacademy.interior.assistant.application.port.out.LlmResponse
import com.swacademy.interior.assistant.application.port.out.LlmRole
import com.swacademy.interior.assistant.application.port.out.ToolSpec
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.kotlinModule
import java.time.Duration

/**
 * 쇼핑 도우미 모델 설정 (interior.assistant).
 * 키는 .env 의 ANTHROPIC_API_KEY 에서 읽고 로그·응답에 남기지 않는다
 */
@ConfigurationProperties(prefix = "interior.assistant")
data class AssistantProperties(
    val apiKey: String = "",
    val model: String = "claude-sonnet-5-5",
    val maxTokens: Int = 1_024,
    val baseUrl: String = "https://api.anthropic.com",
    val timeout: Duration = Duration.ofSeconds(60),
) {
    override fun toString(): String = "AssistantProperties(model=$model, maxTokens=$maxTokens, baseUrl=$baseUrl, apiKey=${if (apiKey.isBlank()) "없음" else "있음"})"
}

@Configuration
@EnableConfigurationProperties(AssistantProperties::class)
class AssistantConfig

/** Claude Messages API (tool use). 대화·도구를 Anthropic 형식으로 바꿔 보내고, 응답 블록(text·tool_use)을 되돌린다 */
@Component
class AnthropicLanguageModel(
    private val properties: AssistantProperties,
) : LanguageModelPort {
    private val log = LoggerFactory.getLogger(javaClass)
    private val json = JsonMapper.builder().addModule(kotlinModule()).build()
    private val http = RestClient.builder()
        .baseUrl(properties.baseUrl)
        .requestFactory(SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(Duration.ofSeconds(10))
            setReadTimeout(properties.timeout)
        })
        .build()

    init {
        log.info("쇼핑 도우미 모델: {}", properties)
    }

    override fun isEnabled(): Boolean = properties.apiKey.isNotBlank()

    override fun respond(system: String, messages: List<LlmMessage>, tools: List<ToolSpec>): LlmResponse {
        if (!isEnabled()) throw LanguageModelException("API 키가 없습니다")
        val body = buildMap<String, Any?> {
            put("model", properties.model)
            put("max_tokens", properties.maxTokens)
            put("system", system)
            put("messages", messages.map(::toWire))
            if (tools.isNotEmpty()) put("tools", tools.map { mapOf("name" to it.name, "description" to it.description, "input_schema" to it.inputSchema) })
        }
        val raw = try {
            http.post()
                .uri("/v1/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .header("x-api-key", properties.apiKey)
                .header("anthropic-version", API_VERSION)
                .body(json.writeValueAsString(body))
                .retrieve()
                .body(String::class.java) ?: throw LanguageModelException("빈 응답")
        } catch (e: RestClientException) {
            // 응답 본문에 키가 들어 있지 않지만, 혹시 몰라 상태·종류만 남긴다
            log.warn("Claude 호출 실패: {}", e.javaClass.simpleName)
            throw LanguageModelException("언어 모델 호출 실패", e)
        }
        return fromWire(json.readTree(raw))
    }

    private fun toWire(message: LlmMessage): Map<String, Any?> = mapOf(
        "role" to if (message.role == LlmRole.USER) "user" else "assistant",
        "content" to message.blocks.map { block ->
            when (block) {
                is LlmBlock.Text -> mapOf("type" to "text", "text" to block.text)
                is LlmBlock.ToolCall -> mapOf("type" to "tool_use", "id" to block.id, "name" to block.name, "input" to block.input)
                is LlmBlock.ToolResult -> mapOf("type" to "tool_result", "tool_use_id" to block.callId, "content" to block.content, "is_error" to block.isError)
            }
        },
    )

    @Suppress("UNCHECKED_CAST")
    private fun fromWire(root: JsonNode): LlmResponse {
        val blocks = root.path("content").mapNotNull { node ->
            when (node.path("type").asString()) {
                "text" -> LlmBlock.Text(node.path("text").asString())
                "tool_use" -> LlmBlock.ToolCall(
                    id = node.path("id").asString(),
                    name = node.path("name").asString(),
                    input = json.convertValue(node.path("input"), Map::class.java) as Map<String, Any?>,
                )
                else -> null // thinking 등 다른 블록은 쓰지 않는다
            }
        }
        if (blocks.isEmpty()) throw LanguageModelException("응답에 내용이 없습니다 (stop_reason=${root.path("stop_reason").asString()})")
        return LlmResponse(blocks)
    }

    companion object {
        const val API_VERSION = "2023-06-01"
    }
}
