package com.swacademy.interior.assistant.application.service

import com.swacademy.interior.assistant.application.port.`in`.ConversationHistoryUseCase
import com.swacademy.interior.assistant.application.port.`in`.ConversationNotFound
import com.swacademy.interior.assistant.application.port.`in`.ConversationView
import com.swacademy.interior.assistant.application.port.out.AssistantConversationRepository
import com.swacademy.interior.assistant.domain.AssistantConversation
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class ConversationHistoryService(
    private val conversations: AssistantConversationRepository,
    private val products: ProductRepository,
) : ConversationHistoryUseCase {

    @Transactional(readOnly = true)
    override fun conversations(memberId: String): List<AssistantConversation> =
        conversations.findTop30ByMemberIdOrderByUpdatedAtDesc(memberId)

    @Transactional(readOnly = true)
    override fun conversation(memberId: String, conversationId: String): ConversationView {
        val c = owned(memberId, conversationId)
        val ids = c.turns().flatMap { it.productIdList() }.distinct().map(::ProductId)
        return ConversationView(c, products.findAllByIds(ids).associateBy { it.id.value })
    }

    override fun delete(memberId: String, conversationId: String) = conversations.delete(owned(memberId, conversationId))

    private fun owned(memberId: String, id: String): AssistantConversation =
        conversations.findById(id)?.takeIf { it.isOwnedBy(memberId) } ?: throw ConversationNotFound(id)
}
