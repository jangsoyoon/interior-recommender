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

    /** 학습 데이터 리뷰어 한 명이 이 상품들에 쓴 리뷰 본문 (본문이 적재된 것만) */
    fun bodiesOf(reviewerId: String, itemIds: Collection<ProductId>): Map<ProductId, String> = emptyMap()

    /** 시연 회원이 지운(숨긴) 학습 데이터 리뷰의 상품 */
    fun hiddenItemIds(memberId: String): Set<ProductId> = emptySet()
}
