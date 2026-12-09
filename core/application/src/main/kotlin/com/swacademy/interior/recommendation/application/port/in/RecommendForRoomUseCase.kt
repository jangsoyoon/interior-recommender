package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.RecommendedItem
import java.util.UUID

/**
 * 사진으로 시작하는 흐름의 첫 단계: 기준 상품 없이, 분석된 공간에 어울리는 상품을 한 품목 안에서 추천한다.
 * (예: 이 방에 어울리는 식탁 → 사용자가 하나를 고르면 그 식탁을 기준으로 나머지 품목을 추천)
 */
interface RecommendForRoomUseCase {
    fun recommend(command: RecommendForRoomCommand): RoomRecommendation
}

data class RecommendForRoomCommand(
    val analysisId: String,
    val category: Category,
    val limit: Int = 12,
    /** 로그인한 회원이면 저장한 상품으로 취향을 반영한다 */
    val memberId: String? = null,
    /** 어떤 방인지 (어른·아이·아기). 맞지 않는 상품은 거른다 (AudiencePolicy) */
    val roomFor: Audience = Audience.ADULT,
    /** 분위기(추구미) 사진의 가구를 따를 품목. 나머지 품목은 지금 방의 가구를 기준으로 찾는다 */
    val fromMood: Set<Category> = emptySet(),
) {
    init {
        require(limit in 1..50) { "limit은 1~50 사이여야 합니다" }
    }
}

class RoomRecommendation(
    val analysisId: String,
    val category: Category,
    val items: List<RecommendedItem>,
    val modelVersion: String,
    val recommendationId: String = UUID.randomUUID().toString(),
)
