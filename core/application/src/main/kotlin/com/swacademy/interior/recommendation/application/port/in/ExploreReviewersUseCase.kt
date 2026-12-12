package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.Review
import com.swacademy.interior.recommendation.domain.ReviewerModel
import com.swacademy.interior.recommendation.domain.ReviewerSummary

/**
 * "리뷰어로 체험하기": 학습 데이터의 리뷰어 한 명으로 들어가, 그 사람이 리뷰한 상품과
 * 모델(SPiKE 사용자 벡터)이 그 사람에게 추천하는 상품을 나란히 본다. 모델이 무엇을 배웠는지 보여 주는 시연용
 */
interface ExploreReviewersUseCase {
    /** 둘러볼 리뷰어 몇 명 (리뷰가 많은 사람일수록 보기 좋아서 minReviews 이상만) */
    fun sample(query: SampleReviewersQuery): List<ReviewerSummary>

    /** 없는 리뷰어면 RecommendationException.ReviewerNotFound */
    fun explore(query: ExploreReviewerQuery): ReviewerExploration
}

data class SampleReviewersQuery(
    val model: ReviewerModel? = null,
    val minReviews: Int = 5,
    val limit: Int = 24,
    val seed: Long = 0,
) {
    init {
        require(limit in 1..100) { "limit은 1~100 사이여야 합니다" }
        require(minReviews in 1..100) { "minReviews는 1~100 사이여야 합니다" }
    }
}

data class ExploreReviewerQuery(
    val model: ReviewerModel,
    val reviewerId: String,
    val limit: Int = 24,
    /**
     * true: 서비스 화면용. 모델 추천에서 한 품목이 줄을 채우지 않게 품목마다 개수를 제한한다.
     * false: 모델 실험 화면용. 모델 점수 순서 그대로
     */
    val diversify: Boolean = false,
) {
    init {
        require(reviewerId.isNotBlank() && reviewerId.length <= 64) { "리뷰어 ID가 올바르지 않습니다" }
        require(limit in 1..60) { "limit은 1~60 사이여야 합니다" }
    }
}

class ReviewerExploration(
    val reviewer: ReviewerSummary,
    /** 리뷰한 상품 (최근 순). 카탈로그에서 빠진 상품은 없다 */
    val history: List<ReviewedProduct>,
    /** 모델이 추천하는 상품 (점수 높은 순, 이미 리뷰한 상품 제외) */
    val recommendations: List<ScoredProduct>,
    /** 추천을 매긴 모델 버전. 사용자 벡터가 없으면 null (추천이 비어 있다) */
    val modelVersion: String?,
    /**
     * 취향이 비슷한 리뷰어들(사용자 벡터 코사인)이 높게 평가한 상품. 이 사람이 리뷰한 적 없는 품목을 먼저,
     * 품목마다 개수를 제한해서 (같은 품목만 다시 권하지 않게). 위 recommendations 와 겹치는 상품은 뺀다
     */
    val fromSimilar: List<SimilarPick> = emptyList(),
    /** fromSimilar 를 모은 비슷한 리뷰어 수 */
    val similarReviewers: Int = 0,
)

/** @param likedBy 이 상품을 높게 평가한 비슷한 리뷰어 수, score = 그 리뷰어들의 코사인 합 */
class SimilarPick(val product: Product, val score: Double, val likedBy: Int)

/**
 * body: 리뷰 본문 (상품 리뷰로 적재된 경우만, 마이페이지에서 고칠 때 채워 둔다)
 * hidden: 회원이 이 리뷰를 지웠다 (구매 기록에는 산 상품으로 남고, 내 리뷰에서는 빠진다)
 */
class ReviewedProduct(val product: Product, val review: Review, val body: String? = null, val hidden: Boolean = false)

class ScoredProduct(val product: Product, val score: Double)
