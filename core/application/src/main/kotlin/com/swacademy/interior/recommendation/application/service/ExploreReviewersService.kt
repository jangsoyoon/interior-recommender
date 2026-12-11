package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.ExploreReviewerQuery
import com.swacademy.interior.recommendation.application.port.`in`.ExploreReviewersUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ReviewedProduct
import com.swacademy.interior.recommendation.application.port.`in`.ReviewerExploration
import com.swacademy.interior.recommendation.application.port.`in`.SampleReviewersQuery
import com.swacademy.interior.recommendation.application.port.`in`.ScoredProduct
import com.swacademy.interior.recommendation.application.port.`in`.SimilarPick
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.ReviewerDirectoryPort
import com.swacademy.interior.recommendation.application.port.out.ReviewerTastePort
import com.swacademy.interior.recommendation.domain.CategoryDiversity
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.ReviewerModel
import com.swacademy.interior.recommendation.domain.ReviewerSummary
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class ExploreReviewersService(
    private val directory: ReviewerDirectoryPort,
    private val taste: ReviewerTastePort,
    private val products: ProductRepository,
) : ExploreReviewersUseCase {

    override fun sample(query: SampleReviewersQuery): List<ReviewerSummary> =
        if (!directory.isEnabled()) emptyList()
        else directory.sample(query.model, query.minReviews, query.limit, query.seed)

    /**
     * 리뷰한 상품 → 카탈로그 상품으로 바꿔 최근 순. 추천은 이미 리뷰한 상품을 빼고 점수 순.
     * 카탈로그에서 빠진 상품은 화면에 낼 수 없어 건너뛰므로, 넉넉히 받아 limit 개를 채운다
     */
    override fun explore(query: ExploreReviewerQuery): ReviewerExploration {
        val reviewer = directory.summary(query.model, query.reviewerId) ?: throw RecommendationException.ReviewerNotFound(query.reviewerId)
        val reviews = directory.reviewsOf(reviewer.model, reviewer.id)
        val reviewedIds = reviews.map { it.itemId }.toSet()

        val fetch = query.limit * if (query.diversify) DIVERSE_OVERFETCH else OVERFETCH
        val scores = taste.topFor(reviewer.model, reviewer.id, fetch, exclude = reviewedIds)
        val neighbors = taste.similarReviewers(reviewer.model, reviewer.id, NEIGHBORS).filter { it.second > 0 }
        val votes = votesOf(reviewer.model, neighbors, reviewedIds)
        val byId = products.findAllByIds(reviewedIds + scores.items.map { it.first } + votes.keys).associateBy { it.id }

        val history = reviews.sortedByDescending { it.reviewedAt }
            .mapNotNull { review -> byId[review.itemId]?.let { ReviewedProduct(it, review) } }
        val ranked = scores.items.mapNotNull { (id, score) -> byId[id]?.let { ScoredProduct(it, score) } }
        val recommendations = if (query.diversify) {
            CategoryDiversity.pick(ranked, { it.product.category }, query.limit, PER_CATEGORY)
        } else {
            ranked.take(query.limit)
        }

        val shown = recommendations.map { it.product.id }.toSet()
        val reviewedCategories = history.map { it.product.category }.toSet()
        val similar = votes.entries
            .mapNotNull { (id, vote) -> byId[id]?.takeIf { id !in shown }?.let { SimilarPick(it, vote.score, vote.count) } }
            .sortedWith(compareByDescending<SimilarPick> { it.score }.thenByDescending { it.likedBy })
        // 리뷰한 적 없는 품목을 먼저 (그런 상품이 없을 때만 같은 품목도)
        val fresh = similar.filter { it.product.category !in reviewedCategories }.ifEmpty { similar }
        val fromSimilar = CategoryDiversity.pick(fresh, { it.product.category }, query.limit, PER_CATEGORY)

        return ReviewerExploration(reviewer, history, recommendations, scores.modelVersion, fromSimilar, neighbors.size)
    }

    /** 비슷한 리뷰어들이 높게 평가한(별 4 이상, 별점 없으면 좋아한 것으로) 상품마다 그 리뷰어들의 코사인 합과 수 */
    private fun votesOf(model: ReviewerModel, neighbors: List<Pair<String, Double>>, exclude: Set<ProductId>): Map<ProductId, Vote> {
        val votes = mutableMapOf<ProductId, Vote>()
        for ((neighborId, similarity) in neighbors) {
            directory.reviewsOf(model, neighborId)
                .filter { (it.rating ?: LIKED_RATING) >= LIKED_RATING && it.itemId !in exclude }
                .map { it.itemId }
                .distinct()
                .forEach { id -> votes[id] = (votes[id] ?: Vote()).add(similarity) }
        }
        return votes
    }

    private data class Vote(val score: Double = 0.0, val count: Int = 0) {
        fun add(similarity: Double) = Vote(score + similarity, count + 1)
    }

    companion object {
        private const val OVERFETCH = 3
        /** 품목마다 개수를 제한하면 많이 버려지므로 더 넉넉히 */
        private const val DIVERSE_OVERFETCH = 10
        /** 한 줄에서 한 품목은 이만큼까지 */
        private const val PER_CATEGORY = 3
        /** 취향이 비슷한 리뷰어 몇 명의 평가를 모을지 */
        private const val NEIGHBORS = 30
        private const val LIKED_RATING = 4.0
    }
}
