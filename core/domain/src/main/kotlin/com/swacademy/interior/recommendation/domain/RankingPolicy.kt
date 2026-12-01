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

    /** 한 품목 줄에 같은 브랜드는 최대 이 개수까지 */
    const val MAX_PER_BRAND = 2

    /**
     * 다양성: 점수 순서를 지키면서 같은 브랜드는 maxPerBrand개까지만 고른다.
     * 같은 회사가 등받이만 다른 시리즈를 같은 색으로 여러 모델 팔면, 속성·사진이 거의 같아 상위를 독차지하기 때문.
     * 다른 브랜드가 모자라서 limit을 못 채우면, 건너뛴 상품으로 점수 순서대로 채운다.
     * 브랜드가 없는 상품은 제한하지 않는다.
     *
     * @param ranked 이미 점수 순으로 정렬된 목록
     */
    fun <T> diversifyByBrand(ranked: List<T>, limit: Int, maxPerBrand: Int = MAX_PER_BRAND, product: (T) -> Product): List<T> {
        val picked = mutableListOf<T>()
        val skipped = mutableListOf<T>()
        val perBrand = mutableMapOf<String, Int>()
        for (item in ranked) {
            if (picked.size == limit) break
            val brand = product(item).attributes.brand
            if (brand == null || perBrand.getOrDefault(brand, 0) < maxPerBrand) {
                picked += item
                if (brand != null) perBrand.merge(brand, 1, Int::plus)
            } else {
                skipped += item
            }
        }
        return picked + skipped.take(limit - picked.size)
    }

    private fun quantile(values: List<Double>, q: Double): Double {
        val sorted = values.sorted()
        val position = q * (sorted.size - 1)
        val lower = floor(position).toInt()
        val upper = minOf(lower + 1, sorted.size - 1)
        val fraction = position - lower
        return sorted[lower] + (sorted[upper] - sorted[lower]) * fraction
    }
}
