package com.swacademy.interior.assistant.domain

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OrderColumn
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * 로그인 회원의 쇼핑 도우미 대화 (도우미 창의 "이전 대화"). 제목은 첫 질문.
 * 오래된 턴은 MAX_TURNS 를 넘으면 앞에서부터 버린다
 */
@Entity
@Table(name = "assistant_conversation")
class AssistantConversation private constructor(
    @Id
    @Column(name = "conversation_id")
    val id: String,

    @Column(name = "member_id", nullable = false)
    val memberId: String,

    @Column(name = "title", nullable = false)
    val title: String,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,
) {
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = createdAt
        protected set

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "assistant_turn", joinColumns = [JoinColumn(name = "conversation_id")])
    @OrderColumn(name = "turn_order")
    protected var turns: MutableList<ConversationTurn> = mutableListOf()

    fun turns(): List<ConversationTurn> = turns.toList()

    fun isOwnedBy(memberId: String?): Boolean = memberId != null && this.memberId == memberId

    /** 질문과 답을 한 쌍으로 남긴다 */
    fun record(question: ConversationTurn, answer: ConversationTurn, at: Instant = Instant.now()) {
        require(question.role == ChatRole.USER && answer.role == ChatRole.ASSISTANT) { "질문 다음에 답을 남겨야 합니다" }
        turns += question
        turns += answer
        while (turns.size > MAX_TURNS) turns.removeAt(0)
        updatedAt = at
    }

    override fun equals(other: Any?): Boolean = other is AssistantConversation && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val MAX_TURNS = 60
        const val TITLE_MAX = 40

        fun start(memberId: String, firstQuestion: String, at: Instant = Instant.now()): AssistantConversation {
            require(memberId.isNotBlank()) { "회원 번호가 비어 있습니다" }
            val title = firstQuestion.trim().replace(Regex("""\s*\([A-Za-z0-9_-]{4,32}\)$"""), "").take(TITLE_MAX).ifBlank { "새 대화" }
            return AssistantConversation(UUID.randomUUID().toString(), memberId, title, at)
        }
    }
}

/** 대화의 한 마디. 도우미 답이면 보여 준 상품·선택지·상품별 이유도 함께 (다시 열었을 때 그대로 그린다) */
@Embeddable
class ConversationTurn(
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    val role: ChatRole,

    @Column(name = "text", nullable = false)
    val text: String,

    /** 쉼표로 이은 상품 ID */
    @Column(name = "product_ids", nullable = false)
    val productIds: String = "",

    /** 줄바꿈으로 이은 선택지 */
    @Column(name = "choices", nullable = false)
    val choices: String = "",

    /** "상품ID<탭>이유" 줄들 */
    @Column(name = "notes", nullable = false)
    val notes: String = "",
) {
    fun productIdList(): List<String> = productIds.split(',').filter { it.isNotBlank() }
    fun choiceList(): List<String> = choices.lines().filter { it.isNotBlank() }
    fun noteMap(): Map<String, String> = notes.lines().mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab <= 0) null else line.substring(0, tab) to line.substring(tab + 1)
    }.toMap()

    companion object {
        fun question(text: String) = ConversationTurn(ChatRole.USER, text)

        fun answer(text: String, productIds: List<String>, choices: List<String>, notes: Map<String, String>) = ConversationTurn(
            ChatRole.ASSISTANT,
            text,
            productIds.joinToString(","),
            choices.joinToString("\n"),
            notes.entries.joinToString("\n") { "${it.key}\t${it.value.replace('\n', ' ')}" },
        )
    }
}
