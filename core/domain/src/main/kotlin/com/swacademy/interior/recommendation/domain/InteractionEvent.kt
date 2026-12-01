package com.swacademy.interior.recommendation.domain

import java.time.Instant

/** 사용자 행동 종류. 팀 공통 약속 ③의 eventType */
enum class InteractionType {
    /** 추천 결과를 화면에 보여 줌 */
    IMPRESSION,

    /** 상품 카드를 눌러 자세히 봄 */
    CLICK,

    /** 저장(찜) */
    SAVE;

    /** 재학습에서 사용자-상품 상호작용으로 쓰는 반응인지 (노출만 있고 반응이 없는 건 학습에 넣지 않음) */
    fun isFeedback(): Boolean = this != IMPRESSION
}

/**
 * 추천에 대한 사용자 행동 하나 (팀 공통 약속 ③ 행동 로그 형식).
 * 한 번 생기면 바뀌지 않는 기록이라 상태 변경 메서드가 없다.
 */
data class InteractionEvent(
    val eventId: String,
    val type: InteractionType,
    val occurredAt: Instant,
    /** 가명 ID. 이름·이메일 같은 개인정보는 넣지 않는다 */
    val userId: String,
    val sessionId: String,
    val recommendationId: String,
    val itemId: ProductId,
    val anchorItemId: ProductId?,
    /** 화면에서의 순위 (1부터) */
    val position: Int,
    /** 화면의 어느 영역인지 (예: 품목 이름) */
    val surface: String,
    val modelVersion: String,
    val context: Map<String, String> = emptyMap(),
) {
    init {
        require(eventId.isNotBlank()) { "eventId가 비어 있습니다" }
        require(userId.isNotBlank()) { "userId가 비어 있습니다" }
        require(sessionId.isNotBlank()) { "sessionId가 비어 있습니다" }
        require(recommendationId.isNotBlank()) { "recommendationId가 비어 있습니다" }
        require(position >= 1) { "position은 1 이상이어야 합니다" }
        require(!occurredAt.isAfter(Instant.now().plusSeconds(300))) { "occurredAt이 미래입니다" }
    }
}
