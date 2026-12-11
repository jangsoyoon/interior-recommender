package com.swacademy.interior.assistant.adapter.`in`.web

import com.swacademy.interior.assistant.application.port.`in`.AssistantCommand
import com.swacademy.interior.assistant.application.port.`in`.ConversationHistoryUseCase
import com.swacademy.interior.assistant.application.port.`in`.ShoppingAssistantUseCase
import com.swacademy.interior.assistant.domain.ChatMessage
import com.swacademy.interior.assistant.domain.ChatRole
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.adapter.`in`.web.ProductSummaryResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.toSummary
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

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
        val reply = assistant.chat(
            AssistantCommand(
                messages,
                principal?.memberId,
                body.analysisId?.takeIf { it.isNotBlank() },
                body.conversationId?.takeIf { it.isNotBlank() },
                body.page?.takeIf { it.startsWith("/") },
            ),
        )
        return AssistantChatResponse(reply.text, reply.products.map { it.toSummary() }, reply.usedTools, reply.choices, reply.notes, reply.conversationId, reply.criteria)
    }
}

/**
 * 쇼핑 도우미 이전 대화 (로그인 회원)
 *  GET    /api/v1/me/assistant/conversations        최근 순
 *  GET    /api/v1/me/assistant/conversations/{id}   대화 하나 (상품 카드까지)
 *  DELETE /api/v1/me/assistant/conversations/{id}
 */
@RestController
@RequestMapping("/api/v1/me/assistant/conversations")
class AssistantHistoryController(
    private val history: ConversationHistoryUseCase,
) {
    @GetMapping
    fun list(@AuthenticationPrincipal principal: MemberPrincipal): List<ConversationSummaryResponse> =
        history.conversations(principal.memberId).map { ConversationSummaryResponse(it.id, it.title, it.updatedAt) }

    @GetMapping("/{id}")
    fun one(@AuthenticationPrincipal principal: MemberPrincipal, @PathVariable id: String): ConversationResponse {
        val view = history.conversation(principal.memberId, id)
        return ConversationResponse(
            view.conversation.id,
            view.conversation.title,
            view.conversation.turns().map { t ->
                TurnResponse(
                    role = t.role.name.lowercase(),
                    text = t.text,
                    products = t.productIdList().mapNotNull { view.products[it]?.toSummary() },
                    choices = t.choiceList(),
                    notes = t.noteMap(),
                )
            },
        )
    }

    @DeleteMapping("/{id}")
    fun delete(@AuthenticationPrincipal principal: MemberPrincipal, @PathVariable id: String): ResponseEntity<Void> {
        history.delete(principal.memberId, id)
        return ResponseEntity.noContent().build()
    }
}

data class ConversationSummaryResponse(val conversationId: String, val title: String, val updatedAt: Instant)

data class ConversationResponse(val conversationId: String, val title: String, val turns: List<TurnResponse>)

data class TurnResponse(
    val role: String,
    val text: String,
    val products: List<ProductSummaryResponse>,
    val choices: List<String>,
    val notes: Map<String, String>,
)

data class AssistantChatRequest(
    @field:NotEmpty @field:Size(max = 40) val messages: List<AssistantChatMessage>,
    /** 이 브라우저에서 마지막으로 본 내 방 분석 ID (선택) */
    @field:Size(max = 64) val analysisId: String? = null,
    /** 이어 가는 대화 (로그인 회원) */
    @field:Size(max = 64) val conversationId: String? = null,
    /** 지금 보고 있는 화면 주소 (선택) */
    @field:Size(max = 200) val page: String? = null,
)

data class AssistantChatMessage(val role: String, @field:Size(min = 1, max = 1000) val text: String)

data class AssistantChatResponse(
    val text: String,
    val products: List<ProductSummaryResponse>,
    /** 이번 답에서 도우미가 쓴 도구 (search_products · product_detail · matching_items · trending) */
    val usedTools: List<String>,
    /** 되물을 때 누를 수 있는 선택지 */
    val choices: List<String>,
    /** 상품 ID → 카드에 붙일 한 줄 이유 */
    val notes: Map<String, String>,
    /** 이 답이 저장된 대화 (로그인 회원만) */
    val conversationId: String?,
    /** 도우미가 세운 상황 기준. 화면이 다음 질문 때 이 답 끝에 [기준: …] 으로 붙여 보낸다 */
    val criteria: String? = null,
)
