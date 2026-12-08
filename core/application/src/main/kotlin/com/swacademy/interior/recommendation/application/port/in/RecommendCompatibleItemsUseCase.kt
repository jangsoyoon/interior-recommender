package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.Recommendation

/** 기준 상품을 고르면, 함께 둘 품목마다 어울리는 상품을 추천한다. 공간 분석 번호가 있으면 공간과의 어울림도 반영한다. */
interface RecommendCompatibleItemsUseCase {
    fun recommend(command: RecommendCommand): Recommendation
}

data class RecommendCommand(
    val anchorId: ProductId,
    val topN: Int = 5,
    val analysisId: String? = null,
    /** 로그인한 회원이면 저장한 상품으로 취향을 반영한다 */
    val memberId: String? = null,
    /** 어떤 방인지 (어른·아이·아기). 맞지 않는 상품은 거른다 (AudiencePolicy) */
    val roomFor: Audience = Audience.ADULT,
) {
    init {
        require(topN in 1..50) { "topN은 1~50 사이여야 합니다" }
    }
}
