package com.swacademy.interior.recommendation.domain

import kotlin.math.floor

/** 순위와 관련된 추천 규칙 */
object RankingPolicy {

    /** 숨은 상품 기준: 카테고리 안에서 인기도(아마존 평점 수 기준) 상위 20%에 들지 않으면 숨은 상품 */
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
     * 학습 모델 어울림을 후보 카테고리 안에서 0~1로 편다. 벡터가 없는 후보는 중립값(점수 있는 후보들의 평균).
     *  - 없다고 0을 주면 "모델에 없는 상품"이 벌을 받는다. 평가에서도 중립 처리로 쟀다
     *  - 점수 있는 후보가 없거나 모두 같으면 빈 맵 (어울림 항목을 아예 더하지 않는다)
     */
    fun normalizePairSimilarity(raw: Map<ProductId, Double>, candidateIds: Collection<ProductId>): Map<ProductId, Double> {
        val present = raw.filterKeys { it in candidateIds }
        if (present.isEmpty()) return emptyMap()
        val lo = present.values.min()
        val hi = present.values.max()
        if (hi <= lo) return emptyMap()
        val scaled = present.mapValues { (_, v) -> (v - lo) / (hi - lo) }
        val neutral = scaled.values.average()
        return candidateIds.associateWith { scaled[it] ?: neutral }
    }

    /**
     * 카테고리 후보 중 숨은 상품(인기도가 상위 20%에 들지 않는 상품)의 ID.
     * 기준값은 인기도의 80% 분위수 (파이썬 numpy.quantile 기본값과 같은 선형 보간).
     */
    fun hiddenGemsAmong(candidates: List<Product>): Set<ProductId> {
        if (candidates.isEmpty()) return emptySet()
        val cut = quantile(candidates.map { it.popularity().toDouble() }, HEAD_QUANTILE)
        return candidates.filter { it.popularity() <= cut }.map { it.id }.toSet()
    }

    /** 어울림 점수 높은 순, 같으면 인기도 높은 순 */
    val byCompatibility: Comparator<Pair<Product, ScoreBreakdown>> =
        compareByDescending<Pair<Product, ScoreBreakdown>> { it.second.total() }
            .thenByDescending { it.first.popularity() }

    /** 한 품목 줄에 같은 브랜드는 최대 이 개수까지 */
    const val MAX_PER_BRAND = 2

    /**
     * 한 품목 줄에 숨은 상품은 최대 이 개수까지.
     * 방 꾸미기처럼 리뷰가 적은 상품이 많은 품목에서는 줄 전체가 리뷰 한 자릿수 상품이 되어 믿기 어렵고,
     * 숨은 상품 표시도 거의 모든 카드에 붙어 의미가 없어졌다. 검증된 상품 사이에 발견거리를 두세 개 섞는 구성
     */
    const val MAX_HIDDEN_PER_ROW = 2

    /**
     * 숨은 상품 제한을 넘겨도 숨은 상품을 그대로 두는 기준. 리뷰 많은 상품의 점수가 건너뛴 숨은 상품 점수의
     * 이 비율보다 낮으면, 리뷰만 많고 덜 어울리는 상품이 자리를 차지하지 않게 숨은 상품을 먼저 둔다.
     * (미니멀 침실의 벽 장식 줄에 캠프파이어 그림·가족사진 콜라주가 들어오던 문제)
     */
    const val KEEP_HIDDEN_MARGIN = 0.9

    /**
     * 한 품목 줄 구성. 점수 순서를 지키면서:
     *  1. 같은 상품의 변형(아마존이 사이즈·색만 다르게 따로 올린 것)은 하나만. 다시 채울 때도 쓰지 않는다
     *  2. 같은 브랜드는 maxPerBrand개까지 (등받이만 다른 시리즈가 상위를 독차지하지 않게). 브랜드 없는 상품은 제한 없음
     *  3. 숨은 상품은 maxHidden개까지. 단, 대신 들어올 상품이 건너뛴 숨은 상품보다 많이 뒤처지면(score 비율 < keepHiddenMargin)
     *     숨은 상품을 그대로 둔다. score 를 넘기지 않으면 이 여유 없이 제한만 적용
     * 자리가 모자라면 건너뛴 상품으로 점수 순서대로 채운다. 먼저 숨은 상품 제한만 풀고(브랜드 제한은 지킴),
     * 그래도 모자라면 브랜드 제한까지 푼다 (리뷰 적은 상품뿐인 품목에서도 같은 브랜드가 다시 독차지하지 않게).
     *
     * @param ranked 이미 점수 순으로 정렬된 목록
     * @param hiddenGems 숨은 상품 ID (hiddenGemsAmong)
     * @param score 어울림 점수 (숨은 상품 여유 비교용)
     */
    fun <T> composeRow(
        ranked: List<T>,
        limit: Int,
        hiddenGems: Set<ProductId>,
        maxPerBrand: Int = MAX_PER_BRAND,
        maxHidden: Int = MAX_HIDDEN_PER_ROW,
        keepHiddenMargin: Double = KEEP_HIDDEN_MARGIN,
        score: ((T) -> Double)? = null,
        product: (T) -> Product,
    ): List<T> {
        val picked = mutableListOf<T>()
        val deferred = mutableListOf<T>()  // 건너뛴 상품 (점수 순서 유지)
        val seenVariants = mutableSetOf<String>()
        val perBrand = mutableMapOf<String, Int>()
        var hidden = 0

        fun isHidden(item: T) = product(item).id in hiddenGems
        fun brandFull(p: Product) = p.attributes.brand?.let { perBrand.getOrDefault(it, 0) >= maxPerBrand } ?: false
        fun take(item: T) {
            picked += item
            product(item).attributes.brand?.let { perBrand.merge(it, 1, Int::plus) }
            if (isHidden(item)) hidden++
        }
        /** 숨은 상품 제한 때문에만 기다리는 것 중 가장 점수 높은 것 */
        fun waitingHidden(): T? = deferred.firstOrNull { isHidden(it) && !brandFull(product(it)) }

        for (item in ranked) {
            if (picked.size == limit) break
            val p = product(item)
            if (!seenVariants.add(variantKeyOf(p))) continue
            if (brandFull(p) || (isHidden(item) && hidden >= maxHidden)) {
                deferred += item
                continue
            }
            if (score != null && !isHidden(item)) {
                while (picked.size < limit) {
                    val gem = waitingHidden() ?: break
                    if (score(item) >= keepHiddenMargin * score(gem)) break
                    deferred.remove(gem)
                    take(gem)
                }
                if (picked.size == limit) break
                if (brandFull(p)) {
                    deferred += item
                    continue
                }
            }
            take(item)
        }

        // 1차 보충: 숨은 상품 제한만 푼다
        val rest = mutableListOf<T>()
        for (item in deferred) {
            if (picked.size < limit && !brandFull(product(item))) take(item) else rest += item
        }
        // 2차 보충: 브랜드 제한까지 푼다
        return picked + rest.take(limit - picked.size)
    }

    /**
     * 줄에 "숨은 상품" 표시를 붙일 상품. 줄에 들어간 숨은 상품 중 앞에서부터(점수 높은 순) maxBadges개만.
     * 줄 구성(composeRow)과 나눈 이유: 90% 여유 때문에 숨은 상품이 더 들어갈 수 있는데,
     * 그때 전부 표시하면 침대 줄처럼 6개 중 5개에 붙어 표시의 의미(눈여겨볼 발견)가 약해진다
     */
    fun hiddenGemBadges(row: List<Product>, hiddenGems: Set<ProductId>, maxBadges: Int = MAX_HIDDEN_PER_ROW): Set<ProductId> =
        row.map { it.id }.filter { it in hiddenGems }.take(maxBadges).toSet()

    /**
     * 같은 상품의 변형을 알아보는 열쇠: 브랜드 + 상품명(소문자, 글자·숫자만).
     * "Zinus Becky Wood Platform Bed Frame"이 사이즈별로 두 번 나오던 경우를 묶는다.
     * 브랜드가 없으면 "Wood Dining Chair"처럼 흔한 이름이 다른 상품과 겹칠 수 있어서 묶지 않는다 (상품 ID 그대로)
     */
    fun variantKeyOf(product: Product): String {
        val brand = product.attributes.brand?.lowercase() ?: return "id:${product.id.value}"
        val name = product.name.lowercase().replace(NON_WORD, "")
        return "$brand|$name"
    }

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]")

    private fun quantile(values: List<Double>, q: Double): Double {
        val sorted = values.sorted()
        val position = q * (sorted.size - 1)
        val lower = floor(position).toInt()
        val upper = minOf(lower + 1, sorted.size - 1)
        val fraction = position - lower
        return sorted[lower] + (sorted[upper] - sorted[lower]) * fraction
    }
}
