package com.swacademy.interior.assistant.application.port.`in`

import com.swacademy.interior.assistant.domain.ChatMessage
import com.swacademy.interior.recommendation.domain.Product

/**
 * 쇼핑 도우미: 말로 원하는 걸 설명하면 서비스의 검색·상품·어울리는 조합·인기 순위를 직접 찾아보고 골라 준다.
 * 상품은 서비스 카탈로그에 실제로 있는 것만 보여 준다
 */
interface ShoppingAssistantUseCase {
    /** 도우미가 꺼져 있으면 AssistantException.Unavailable */
    fun chat(command: AssistantCommand): AssistantReply
}

class AssistantCommand(
    val messages: List<ChatMessage>,
    /** 로그인 회원이면 추천순에 취향을 반영한다 */
    val memberId: String? = null,
)

class AssistantReply(
    val text: String,
    val products: List<Product>,
    /** 이번 답을 만들며 부른 도구 이름 (화면에 "인기 순위를 살펴봤어요" 같은 흔적을 보여 준다) */
    val usedTools: List<String>,
)

sealed class AssistantException(message: String) : RuntimeException(message) {
    class Unavailable : AssistantException("쇼핑 도우미가 아직 켜져 있지 않아요")
    class Failed(cause: Throwable) : AssistantException("도우미가 답하지 못했어요. 잠시 후 다시 물어봐 주세요") {
        init {
            initCause(cause)
        }
    }
}
