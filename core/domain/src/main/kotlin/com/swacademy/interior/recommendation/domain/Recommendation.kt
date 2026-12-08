package com.swacademy.interior.recommendation.domain

import java.util.UUID

class RecommendedItem(
    val product: Product,
    val breakdown: ScoreBreakdown,
    val hiddenGem: Boolean,
)

/**
 * @param items 가격과 상관없이 어울리는 순서
 * @param samePriceItems 기준 상품과 같은 가격대 안에서만 고른 줄 (기준 상품 가격을 모르면 비어 있다)
 */
class CategoryRecommendation(
    val category: Category,
    val items: List<RecommendedItem>,
    val samePriceItems: List<RecommendedItem> = emptyList(),
)

class Recommendation(
    val anchor: Product,
    val groups: List<CategoryRecommendation>,
    /** 공간 사진 분석 결과가 점수에 반영됐는지 (분석이 아직 안 끝났으면 false) */
    val roomApplied: Boolean = false,
    /** 이 추천 응답의 ID. 화면이 노출·클릭을 기록할 때 같이 보내서, 어떤 추천에서 나온 반응인지 잇는다 */
    val recommendationId: String = UUID.randomUUID().toString(),
    /** 이 추천을 만든 점수 규칙·모델 버전. 버전별 성과를 비교하는 데 쓴다 */
    val modelVersion: String = "unknown",
) {
    fun itemsOf(category: Category): List<RecommendedItem> =
        groups.firstOrNull { it.category == category }?.items.orEmpty()

    fun samePriceItemsOf(category: Category): List<RecommendedItem> =
        groups.firstOrNull { it.category == category }?.samePriceItems.orEmpty()

    /** 같은 가격대 조합을 만들 수 있는지 (기준 상품의 가격대를 알 때만) */
    fun offersSamePrice(): Boolean = anchor.attributes.priceTier != null
}
