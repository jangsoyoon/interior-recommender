package com.swacademy.interior

import com.swacademy.interior.recommendation.application.port.`in`.ReviewerAccountUseCase
import com.swacademy.interior.shopping.application.port.out.DemoPurchasePort
import org.springframework.stereotype.Component

/**
 * 추천(시연 회원의 학습 데이터 리뷰) → 쇼핑(구매 기록) 연결.
 * 학습 데이터 리뷰는 산 상품에 남긴 것이라 그 상품들을 산 것으로 본다 (마이페이지 구매 기록과 같은 기준)
 */
@Component
class DemoPurchaseBridge(
    private val reviewerAccounts: ReviewerAccountUseCase,
) : DemoPurchasePort {
    override fun purchasedItemIds(memberId: String): Set<String> =
        reviewerAccounts.reviewsOf(memberId).map { it.product.id.value }.toSet()
}
