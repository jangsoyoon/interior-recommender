package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductReview
import com.swacademy.interior.recommendation.domain.ReviewSort
import com.swacademy.interior.recommendation.domain.ReviewSummary

/** 상품 상세의 리뷰: 별점 요약 + 리뷰 목록 (최신순·별점 높은순·낮은순, 더 보기) */
fun interface ProductReviewsUseCase {
    /** 없는 상품이면 RecommendationException.ProductNotFound */
    fun reviews(query: ProductReviewsQuery): ProductReviews
}

data class ProductReviewsQuery(
    val itemId: ProductId,
    val sort: ReviewSort = ReviewSort.RECENT,
    val limit: Int = 10,
    val offset: Int = 0,
) {
    init {
        require(limit in 1..50) { "limit은 1~50 사이여야 합니다" }
        require(offset in 0..10_000) { "offset은 0~10000 사이여야 합니다" }
    }
}

/** @param summary 첫 쪽(offset 0)에서만 준다. 더 보기 쪽이면 null (화면이 이미 갖고 있다) */
class ProductReviews(val summary: ReviewSummary?, val items: List<ProductReview>)
