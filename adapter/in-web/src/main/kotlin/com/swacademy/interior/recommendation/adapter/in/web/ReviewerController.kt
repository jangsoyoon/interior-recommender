package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.recommendation.application.port.`in`.ExploreReviewerQuery
import com.swacademy.interior.recommendation.application.port.`in`.ExploreReviewersUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ReviewerExploration
import com.swacademy.interior.recommendation.application.port.`in`.SampleReviewersQuery
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.ReviewerModel
import com.swacademy.interior.recommendation.domain.ReviewerSummary
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/**
 * 리뷰어로 체험하기 (학습 데이터의 익명 리뷰어로 모델 추천 보기, 로그인 없이)
 *  GET /api/v1/reviewers?model=room&minReviews=5&limit=24&seed=3
 *  GET /api/v1/reviewers/{model}/{reviewerId}?limit=24
 */
@RestController
@RequestMapping("/api/v1/reviewers")
class ReviewerController(
    private val reviewers: ExploreReviewersUseCase,
) {
    @GetMapping
    fun sample(
        @RequestParam(required = false) model: String?,
        @RequestParam(defaultValue = "5") minReviews: Int,
        @RequestParam(defaultValue = "24") limit: Int,
        @RequestParam(defaultValue = "0") seed: Long,
    ): List<ReviewerSummaryResponse> =
        reviewers.sample(SampleReviewersQuery(ReviewerModel.of(model), minReviews, limit, seed)).map { it.toResponse() }

    @GetMapping("/{model}/{reviewerId}")
    fun explore(
        @PathVariable model: String,
        @PathVariable reviewerId: String,
        @RequestParam(defaultValue = "24") limit: Int,
    ): ReviewerExplorationResponse {
        val m = ReviewerModel.of(model) ?: throw RecommendationException.ReviewerNotFound(reviewerId)
        return reviewers.explore(ExploreReviewerQuery(m, reviewerId, limit)).toResponse()
    }
}

fun ReviewerExploration.toResponse() = ReviewerExplorationResponse(
    reviewer = reviewer.toResponse(),
    modelVersion = modelVersion,
    history = history.map {
        ReviewedProductResponse(it.product.toSummary(), it.review.rating, it.review.title, it.review.reviewedAt)
    },
    recommendations = recommendations.map {
        ScoredProductResponse(it.product.toSummary(), Math.round(it.score * 1000) / 1000.0)
    },
    fromSimilar = fromSimilar.map {
        SimilarProductResponse(it.product.toSummary(), Math.round(it.score * 1000) / 1000.0, it.likedBy)
    },
    similarReviewers = similarReviewers,
)

data class ReviewerSummaryResponse(
    val reviewerId: String,
    /** dining / room */
    val model: String,
    val reviewCount: Int,
    val firstReviewedAt: Instant,
    val lastReviewedAt: Instant,
)

fun ReviewerSummary.toResponse() =
    ReviewerSummaryResponse(id, model.name.lowercase(), reviewCount, firstReviewedAt, lastReviewedAt)

data class ReviewerExplorationResponse(
    val reviewer: ReviewerSummaryResponse,
    /** 추천을 매긴 SPiKE 모델 버전 (사용자 벡터가 없으면 null) */
    val modelVersion: String?,
    /** 리뷰한 상품 (최근 순) */
    val history: List<ReviewedProductResponse>,
    /** 모델 추천 (점수 순, 리뷰한 상품 제외). score = 사용자 벡터 · 상품 벡터 */
    val recommendations: List<ScoredProductResponse>,
    /** 취향이 비슷한 리뷰어들이 높게 평가한 상품 (이 사람이 리뷰한 적 없는 품목 먼저). score = 그 리뷰어들의 코사인 합 */
    val fromSimilar: List<SimilarProductResponse>,
    /** fromSimilar 를 모은 비슷한 리뷰어 수 */
    val similarReviewers: Int,
)

data class SimilarProductResponse(val product: ProductSummaryResponse, val score: Double, val likedBy: Int)

data class ReviewedProductResponse(
    val product: ProductSummaryResponse,
    val rating: Double?,
    val title: String,
    val reviewedAt: Instant,
    /** 내 리뷰(/me/reviews)에서만: 본문이 적재돼 있으면 고치기 창에 채운다 */
    val body: String? = null,
    /** 내 리뷰(/me/reviews)에서만: 회원이 지운 리뷰 (구매 기록에는 산 상품으로 남는다) */
    val hidden: Boolean = false,
)

data class ScoredProductResponse(val product: ProductSummaryResponse, val score: Double)
