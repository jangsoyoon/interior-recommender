package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Audience

/**
 * 상품과 비슷한 상품 (상품 상세의 "비슷한 상품"). 같은 품목 안에서 상품 사진끼리 비교하고, 색·마감·소재를 조금 더한다.
 * 기준 상품 자신은 빠진다. 카탈로그에 없는 상품이면 RecommendationException.ProductNotFound
 */
fun interface FindSimilarToProductUseCase {
    fun similarTo(command: SimilarToProductCommand): SimilarProducts
}

data class SimilarToProductCommand(
    val itemId: String,
    val limit: Int = 12,
    /** 어떤 방인지. 주면 맞지 않는 상품을 거른다 (AudiencePolicy) */
    val roomFor: Audience? = null,
) {
    init {
        require(limit in 1..50) { "limit은 1~50 사이여야 합니다" }
    }
}
