package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.recommendation.application.port.`in`.ProductReviewsQuery
import com.swacademy.interior.recommendation.application.port.`in`.ProductReviewsUseCase
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ReviewSort
import com.swacademy.interior.recommendation.domain.ReviewSummary
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/**
 * 상품 상세 리뷰 (로그인 없이)
 *  GET /api/v1/products/{itemId}/reviews?sort=recent|rating_high|rating_low&limit=10&offset=0
 *  → { summary: { count, average, distribution: { "5": n, … } } | null(더 보기 쪽), items: [...] }
 */
@RestController
class ProductReviewController(
    private val reviews: ProductReviewsUseCase,
) {
    @GetMapping("/api/v1/products/{itemId}/reviews")
    fun reviews(
        @PathVariable itemId: String,
        @RequestParam(required = false) sort: String?,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(defaultValue = "0") offset: Int,
    ): ProductReviewsResponse {
        val result = reviews.reviews(ProductReviewsQuery(ProductId(itemId), ReviewSort.of(sort), limit, offset))
        return ProductReviewsResponse(
            summary = result.summary?.toResponse(),
            items = result.items.map {
                ProductReviewResponse(it.displayName(), it.rating, it.title, it.body, it.reviewedAt, it.verified)
            },
        )
    }
}

data class ProductReviewsResponse(val summary: ReviewSummaryResponse?, val items: List<ProductReviewResponse>)

data class ReviewSummaryResponse(val count: Int, val average: Double?, val distribution: Map<String, Int>)

data class ProductReviewResponse(
    /** 회원 리뷰면 닉네임, 학습 데이터 리뷰면 앞 네 글자만 보이고 가린 ID */
    val reviewer: String,
    val rating: Double?,
    val title: String,
    val body: String,
    val reviewedAt: Instant,
    /** 우리 서비스에서 산 회원이 쓴 리뷰 (구매 인증) */
    val verified: Boolean,
)

private fun ReviewSummary.toResponse() = ReviewSummaryResponse(
    count = count,
    average = average?.let { Math.round(it * 10) / 10.0 },
    distribution = distribution.mapKeys { it.key.toString() },
)
