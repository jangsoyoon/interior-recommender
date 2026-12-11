package com.swacademy.interior.recommendation.domain

import java.time.Instant

/**
 * 상품 상세의 리뷰 한 개. 두 가지가 섞인다:
 *  - 우리 회원이 산 상품에 쓴 리뷰 (verified, 이름 = 닉네임)
 *  - 학습 데이터(아마존 리뷰, 시연용). 리뷰어는 익명화된 ID 만 있어서 앞 네 글자만 남기고 가린다
 */
class ProductReview(
    val itemId: ProductId,
    val reviewerId: String,
    val rating: Double?,
    val title: String,
    val body: String,
    val reviewedAt: Instant,
    /** 우리 회원 리뷰면 닉네임, 학습 데이터 리뷰면 null */
    val reviewerName: String? = null,
    /** 우리 서비스에서 산 사람이 쓴 리뷰 (구매 인증) */
    val verified: Boolean = false,
) {
    /** "AFSKPY37…" → "AFSK****" */
    fun maskedReviewer(): String = reviewerId.take(VISIBLE) + "*".repeat(MASK)

    /** 화면에 보일 리뷰어: 회원 닉네임, 없으면 가린 ID */
    fun displayName(): String = reviewerName ?: maskedReviewer()

    companion object {
        private const val VISIBLE = 4
        private const val MASK = 4
    }
}

/** 상품의 리뷰 요약: 개수, 평균 별점, 별점별 개수 (1~5) */
class ReviewSummary(
    val count: Int,
    val average: Double?,
    val distribution: Map<Int, Int>,
) {
    companion object {
        val EMPTY = ReviewSummary(0, null, (1..5).associateWith { 0 })
    }
}

enum class ReviewSort {
    RECENT, RATING_HIGH, RATING_LOW;

    companion object {
        fun of(value: String?): ReviewSort =
            entries.firstOrNull { it.name.equals(value?.trim()?.replace('-', '_'), ignoreCase = true) } ?: RECENT
    }
}
