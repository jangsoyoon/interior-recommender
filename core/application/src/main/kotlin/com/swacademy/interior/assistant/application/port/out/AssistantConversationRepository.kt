package com.swacademy.interior.assistant.application.port.out

import com.swacademy.interior.assistant.domain.AssistantConversation
import org.springframework.data.repository.Repository

/** 쇼핑 도우미 대화 저장소. Spring Data JPA가 직접 구현한다 */
interface AssistantConversationRepository : Repository<AssistantConversation, String> {
    fun save(conversation: AssistantConversation): AssistantConversation

    fun findById(conversationId: String): AssistantConversation?

    /** 최근에 이어 간 순 */
    fun findTop30ByMemberIdOrderByUpdatedAtDesc(memberId: String): List<AssistantConversation>

    fun delete(conversation: AssistantConversation)
}
