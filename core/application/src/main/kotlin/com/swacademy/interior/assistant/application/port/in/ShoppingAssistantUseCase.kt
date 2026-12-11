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
    /** 이 브라우저에서 마지막으로 본 내 방 분석 (있으면 내 방 기준으로 어울림을 본다) */
    val analysisId: String? = null,
    /** 이어 가는 대화 (로그인 회원이면 서버에 남는다). 비우면 새 대화 */
    val conversationId: String? = null,
    /** 고객이 지금 보고 있는 화면 주소 (예: /start). "이 화면 어떻게 써요?"에 쓴다 */
    val page: String? = null,
)

class AssistantReply(
    val text: String,
    val products: List<Product>,
    /** 이번 답을 만들며 부른 도구 이름 (화면에 "인기 순위를 살펴봤어요" 같은 흔적을 보여 준다) */
    val usedTools: List<String>,
    /** 도우미가 되물을 때 누를 수 있는 선택지 (예: 모던 · 원목 내추럴 · 빈티지). 없으면 빈 목록 */
    val choices: List<String> = emptyList(),
    /** 상품 ID → 카드에 붙일 한 줄 이유 */
    val notes: Map<String, String> = emptyMap(),
    /** 이 답이 저장된 대화 (로그인 회원만, 아니면 null) */
    val conversationId: String? = null,
    /**
     * 도우미가 세운 상황 기준 (예: 고양이 → 가죽 피하기). 화면이 다음 질문 때 도우미 답 끝에 [기준: …] 으로 붙여 보내
     * 이어지는 질문("더 저렴한 것")에도 같은 기준이 걸린다. 기준이 없으면 null
     */
    val criteria: String? = null,
) {
    fun withCriteria(criteria: String?) = AssistantReply(text, products, usedTools, choices, notes, conversationId, criteria)
}

sealed class AssistantException(message: String) : RuntimeException(message) {
    class Unavailable : AssistantException("쇼핑 도우미가 아직 켜져 있지 않아요")
    class Failed(cause: Throwable) : AssistantException("도우미가 답하지 못했어요. 잠시 후 다시 물어봐 주세요") {
        init {
            initCause(cause)
        }
    }
}
