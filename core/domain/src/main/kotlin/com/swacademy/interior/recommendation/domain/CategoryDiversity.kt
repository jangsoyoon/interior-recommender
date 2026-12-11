package com.swacademy.interior.recommendation.domain

/**
 * 추천 목록에서 한 품목이 줄을 채우지 않게 한다 (가구는 같은 품목을 계속 사지 않는다).
 * 점수 순서는 지키면서 품목마다 perCategory 개까지만 앞에 두고, 그래도 limit 이 모자라면 넘친 것을 점수 순으로 뒤에 붙인다
 */
object CategoryDiversity {
    fun <T> pick(ranked: List<T>, categoryOf: (T) -> Category, limit: Int, perCategory: Int): List<T> {
        require(limit >= 0 && perCategory >= 1) { "limit 은 0 이상, perCategory 는 1 이상이어야 합니다" }
        val counts = mutableMapOf<Category, Int>()
        val (first, overflow) = ranked.partition { item ->
            val c = categoryOf(item)
            val n = counts.getOrDefault(c, 0)
            counts[c] = n + 1
            n < perCategory
        }
        return (first.take(limit) + overflow).take(limit)
    }
}
