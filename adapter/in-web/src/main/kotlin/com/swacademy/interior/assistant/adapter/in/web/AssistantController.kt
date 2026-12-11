package com.swacademy.interior.assistant.adapter.`in`.web

import com.swacademy.interior.assistant.application.port.`in`.AssistantCommand
import com.swacademy.interior.assistant.application.port.`in`.ShoppingAssistantUseCase
import com.swacademy.interior.assistant.domain.ChatMessage
import com.swacademy.interior.assistant.domain.ChatRole
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.adapter.`in`.web.ProductSummaryResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.toSummary
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 쇼핑 도우미 (로그인하지 않아도 쓸 수 있다. 로그인했으면 추천순에 취향 반영)
 *  POST /api/v1/assistant/chat { messages: [{ role: "user" | "assistant", text }] } → { text, products, usedTools }
 * 대화는 서버에 저장하지 않는다 (화면이 들고 있다가 매번 보낸다)
 */
@RestController
@RequestMapping("/api/v1/assistant")
class AssistantController(
    private val assistant: ShoppingAssistantUseCase,
) {
    @PostMapping("/chat")
    fun chat(
        @AuthenticationPrincipal principal: MemberPrincipal?,
        @Valid @RequestBody body: AssistantChatRequest,
    ): AssistantChatResponse {
        val messages = body.messages.map {
            ChatMessage(if (it.role.equals("assistant", ignoreCase = true)) ChatRole.ASSISTANT else ChatRole.USER, it.text)
        }
        val reply = assistant.chat(AssistantCommand(messages, principal?.memberId))
        return AssistantChatResponse(reply.text, reply.products.map { it.toSummary() }, reply.usedTools)
    }
}

data class AssistantChatRequest(
    @field:NotEmpty @field:Size(max = 40) val messages: List<AssistantChatMessage>,
)

data class AssistantChatMessage(val role: String, @field:Size(min = 1, max = 1000) val text: String)

data class AssistantChatResponse(
    val text: String,
    val products: List<ProductSummaryResponse>,
    /** 이번 답에서 도우미가 쓴 도구 (search_products · product_detail · matching_items · trending) */
    val usedTools: List<String>,
)
