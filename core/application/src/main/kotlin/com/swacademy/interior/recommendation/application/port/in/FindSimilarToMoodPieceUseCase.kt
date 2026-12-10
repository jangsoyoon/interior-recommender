package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category

/**
 * 결과 화면에서 추구미 사진 속 가구의 + 를 눌렀을 때: 그 가구와 닮은 상품 목록 (같은 품목 안).
 * 사용자가 여기서 하나를 고르면 그 상품을 중심으로 세트를 만든다 (RecommendRoomSetCommand.centerProductId)
 */
interface FindSimilarToMoodPieceUseCase {
    fun find(command: FindSimilarToMoodPieceCommand): SimilarProducts
}

class FindSimilarToMoodPieceCommand(
    val analysisId: String,
    val category: Category,
    val limit: Int = 12,
    val roomFor: Audience = Audience.ADULT,
) {
    init {
        require(limit in 1..50) { "limit은 1~50 사이여야 합니다" }
    }
}
