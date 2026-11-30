package com.swacademy.interior.recommendation.domain

import kotlin.math.floor

/** 순위와 관련된 추천 규칙 */
object RankingPolicy {

    /** 숨은 상품 기준: 카테고리 안에서 리뷰 수 상위 20%에 들지 않으면 숨은 상품 */
    const val HEAD_QUANTILE = 0.8

    /**
     * 원래 코사인 유사도를 후보 카테고리 안에서 0~1로 정규화한다 (최솟값 0, 최댓값 1).
     * 식탁과 의자처럼 종류가 다르면 절대값이 낮아서, 카테고리 안에서의 상대 순위로 본다.
     * 모든 값이 같으면 전부 0.
     */
    fun normalizeImageSimilarity(raw: Map<ProductId, Double>): Map<ProductId, Double> {
        if (raw.isEmpty()) return emptyMap()
        val lo = raw.values.min()
        val hi = raw.values.max()
        if (hi <= lo) return raw.mapValues { 0.0 }
        return raw.mapValues { (_, v) -> (v - lo) / (hi - lo) }
    }

    /**
     * 카테고리 후보 중 숨은 상품(리뷰 수가 상위 20%에 들지 않는 상품)의 ID.
     * 기준값은 리뷰 수의 80% 분위수 (파이썬 numpy.quantile 기본값과 같은 선형 보간).
     */
    fun hiddenGemsAmong(candidates: List<Product>): Set<ProductId> {
        if (candidates.isEmpty()) return emptySet()
        val cut = quantile(candidates.map { it.reviewCount.toDouble() }, HEAD_QUANTILE)
        return candidates.filter { it.reviewCount <= cut }.map { it.id }.toSet()
    }

    /** 어울림 점수 높은 순, 같으면 리뷰 많은 순 */
    val byCompatibility: Comparator<Pair<Product, ScoreBreakdown>> =
        compareByDescending<Pair<Product, ScoreBreakdown>> { it.second.total() }
            .thenByDescending { it.first.reviewCount }

    private fun quantile(values: List<Double>, q: Double): Double {
        val sorted = values.sorted()
        val position = q * (sorted.size - 1)
        val lower = floor(position).toInt()
        val upper = minOf(lower + 1, sorted.size - 1)
        val fraction = position - lower
        return sorted[lower] + (sorted[upper] - sorted[lower]) * fraction
    }
}
