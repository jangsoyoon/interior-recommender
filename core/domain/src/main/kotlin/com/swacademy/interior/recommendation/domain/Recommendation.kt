package com.swacademy.interior.recommendation.domain

class RecommendedItem(
    val product: Product,
    val breakdown: ScoreBreakdown,
    val hiddenGem: Boolean,
)

class CategoryRecommendation(
    val category: Category,
    val items: List<RecommendedItem>,
)

class Recommendation(
    val anchor: Product,
    val groups: List<CategoryRecommendation>,
    /** 공간 사진 분석 결과가 점수에 반영됐는지 (분석이 아직 안 끝났으면 false) */
    val roomApplied: Boolean = false,
) {
    fun itemsOf(category: Category): List<RecommendedItem> =
        groups.firstOrNull { it.category == category }?.items.orEmpty()
}
