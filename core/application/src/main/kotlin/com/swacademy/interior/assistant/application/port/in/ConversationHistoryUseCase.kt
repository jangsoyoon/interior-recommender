package com.swacademy.interior.assistant.application.port.`in`

import com.swacademy.interior.assistant.domain.AssistantConversation
import com.swacademy.interior.recommendation.domain.Product

/** 쇼핑 도우미 이전 대화 (로그인 회원) */
interface ConversationHistoryUseCase {
    /** 최근 순 30개 */
    fun conversations(memberId: String): List<AssistantConversation>

    /** 내 대화가 아니거나 없으면 ConversationNotFound */
    fun conversation(memberId: String, conversationId: String): ConversationView

    fun delete(memberId: String, conversationId: String)
}

/** 대화 + 답에 나온 상품들의 지금 카탈로그 정보 */
class ConversationView(val conversation: AssistantConversation, val products: Map<String, Product>)

class ConversationNotFound(conversationId: String) : RuntimeException("대화를 찾을 수 없어요: $conversationId")
