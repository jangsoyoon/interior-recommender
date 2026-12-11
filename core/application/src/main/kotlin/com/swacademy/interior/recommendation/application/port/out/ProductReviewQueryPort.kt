package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductReview
import com.swacademy.interior.recommendation.domain.ReviewSort
import com.swacademy.interior.recommendation.domain.ReviewSummary

/** 상품 리뷰 조회 (적재해 두고 읽기만 한다) */
interface ProductReviewQueryPort {
    fun summaryOf(itemId: ProductId): ReviewSummary

    /** 같은 순서 안에서는 리뷰어 ID 로 고정해 쪽을 넘겨도 겹치거나 빠지지 않는다 */
    fun page(itemId: ProductId, sort: ReviewSort, limit: Int, offset: Int): List<ProductReview>
}
