package com.swacademy.interior.assistant.application.port.out

/**
 * 도구를 쓸 수 있는 언어 모델 (Claude Messages API 등). 어댑터가 구현한다.
 * 키가 없으면 isEnabled() = false 이고, 도우미는 꺼진 상태로 답한다
 */
interface LanguageModelPort {
    fun isEnabled(): Boolean

    /** 대화와 도구 목록을 주고 다음 응답(글 또는 도구 호출)을 받는다. 실패하면 LanguageModelException */
    fun respond(system: String, messages: List<LlmMessage>, tools: List<ToolSpec>): LlmResponse
}

enum class LlmRole { USER, ASSISTANT }

class LlmMessage(val role: LlmRole, val blocks: List<LlmBlock>)

sealed interface LlmBlock {
    data class Text(val text: String) : LlmBlock
    /** 모델이 부른 도구. input 은 JSON 객체를 Map 으로 */
    data class ToolCall(val id: String, val name: String, val input: Map<String, Any?>) : LlmBlock
    /** 도구 결과 (사용자 차례에 넣어 돌려준다) */
    data class ToolResult(val callId: String, val content: String, val isError: Boolean = false) : LlmBlock
}

class LlmResponse(val blocks: List<LlmBlock>) {
    fun toolCalls(): List<LlmBlock.ToolCall> = blocks.filterIsInstance<LlmBlock.ToolCall>()
    fun text(): String = blocks.filterIsInstance<LlmBlock.Text>().joinToString("\n") { it.text }.trim()
}

/** 도구 설명. inputSchema 는 JSON Schema 객체 */
class ToolSpec(val name: String, val description: String, val inputSchema: Map<String, Any?>)

class LanguageModelException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
