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
) {
    fun itemsOf(category: Category): List<RecommendedItem> =
        groups.firstOrNull { it.category == category }?.items.orEmpty()
}
