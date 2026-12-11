package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ReviewerAccount
import com.swacademy.interior.recommendation.domain.ReviewerKey
import com.swacademy.interior.recommendation.domain.Review
import com.swacademy.interior.recommendation.domain.ReviewerModel
import com.swacademy.interior.recommendation.domain.ReviewerSummary
import org.springframework.data.repository.Repository

/** 학습 데이터 리뷰어 목록과 리뷰 (interior-data scripts/export_reviewers.py 결과를 어댑터가 읽는다). 없으면 꺼진 상태 */
interface ReviewerDirectoryPort {
    fun isEnabled(): Boolean

    /** 같은 사람이 다이닝·방 양쪽에 있을 수 있어서 모델과 함께 찾는다 */
    fun summary(model: ReviewerModel, reviewerId: String): ReviewerSummary?

    /** 오래된 순 */
    fun reviewsOf(model: ReviewerModel, reviewerId: String): List<Review>

    /** 리뷰가 minReviews 개 이상인 리뷰어 중 limit 명 (seed 가 같으면 같은 사람들) */
    fun sample(model: ReviewerModel?, minReviews: Int, limit: Int, seed: Long): List<ReviewerSummary>
}

/** 리뷰어의 사용자 벡터(팀원 user_emb.f32)로 그 모델의 상품을 매긴 점수 */
interface ReviewerTastePort {
    /** 그 모델(다이닝·방)에서 리뷰어의 사용자 벡터로 모든 상품을 "사용자 벡터 · 상품 벡터"로 매겨 위에서 limit 개 (exclude 는 뺀다). 없으면 빈 결과 */
    fun topFor(model: ReviewerModel, reviewerId: String, limit: Int, exclude: Set<ProductId>): ReviewerScores

    /** 같은 모델에서 사용자 벡터가 가장 가까운(코사인) 리뷰어 limit 명, 가까운 순. 자기 자신은 빼고, 없으면 빈 목록 */
    fun similarReviewers(model: ReviewerModel, reviewerId: String, limit: Int): List<Pair<String, Double>>
}

class ReviewerScores(
    /** 점수 높은 순 */
    val items: List<Pair<ProductId, Double>>,
    val modelVersion: String?,
) {
    companion object {
        val NONE = ReviewerScores(emptyList(), null)
    }
}

/** 회원 ↔ 학습 모델 사용자 연결 (reviewer_account) */
interface ReviewerAccountRepository : Repository<ReviewerAccount, String> {
    /** 같은 회원이면 덮어쓴다 */
    fun save(account: ReviewerAccount): ReviewerAccount

    fun findByMemberId(memberId: String): ReviewerAccount?

    fun findByReviewer(reviewer: ReviewerKey): ReviewerAccount?
}
