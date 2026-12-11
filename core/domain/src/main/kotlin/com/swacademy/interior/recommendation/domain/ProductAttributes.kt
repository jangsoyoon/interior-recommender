package com.swacademy.interior.recommendation.domain

import kotlin.math.abs

/** 색상. 세부 색상(Walnut)은 큰 색상(Brown)을 가진다. 세부 색상이 아니면 자기 자신이 큰 색상이다. */
data class Color(val name: String, val base: String = name)

enum class PriceTier {
    BUDGET, MID_RANGE, PREMIUM, LUXURY;

    /** 가격대 단계 차이 (같으면 0, 바로 옆이면 1) */
    fun distanceTo(other: PriceTier): Int = abs(ordinal - other.ordinal)
}

/** 지식그래프에서 온 상품 속성. 두 상품이 무엇을 공유하는지 판단하는 규칙을 가진다. */
data class ProductAttributes(
    val styles: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val colors: Set<Color> = emptySet(),
    val materials: Set<String> = emptySet(),
    val priceTier: PriceTier? = null,
    val brand: String? = null,
) {
    /** 큰 색상 이름 집합. Walnut처럼 세부 색상이면 Brown으로 바뀐다 */
    private val baseColors: Set<String>
        get() = colors.map { it.base }.toSet()

    /** 태그 페이지: 스타일·마감·색상(세부·큰 색)·소재 중 하나라도 이 이름이면 (대소문자 무시) */
    fun hasTag(tag: String): Boolean =
        (styles + finishes + materials + colors.map { it.name } + baseColors).any { it.equals(tag, ignoreCase = true) }

    fun sharedStyles(other: ProductAttributes): Set<String> = styles intersect other.styles
    fun sharedFinishes(other: ProductAttributes): Set<String> = finishes intersect other.finishes
    fun sharedMaterials(other: ProductAttributes): Set<String> = materials intersect other.materials

    fun sharesStyleWith(other: ProductAttributes): Boolean = sharedStyles(other).isNotEmpty()
    fun sharesFinishWith(other: ProductAttributes): Boolean = sharedFinishes(other).isNotEmpty()
    fun sharesMaterialWith(other: ProductAttributes): Boolean = sharedMaterials(other).isNotEmpty()

    /** 둘 다 브랜드가 있고 같을 때만 true (브랜드 정보가 없는 상품끼리 같은 브랜드로 보지 않는다) */
    fun isSameBrandAs(other: ProductAttributes): Boolean = brand != null && brand == other.brand

    /** 가격대 단계 차이. 한쪽이라도 가격대가 없으면 null */
    fun priceDistanceTo(other: ProductAttributes): Int? {
        val mine = priceTier ?: return null
        val theirs = other.priceTier ?: return null
        return mine.distanceTo(theirs)
    }

    /**
     * 큰 색상 기준으로 겹치는 비율 = 겹친 색 수 / 둘 중 많은 쪽 색 수.
     * 투톤끼리 두 색 모두 맞으면 1.0, 한 색만 맞으면 0.5. 한쪽이라도 색이 없으면 0.0.
     * (사람이 판단한 어울림 평가에서 NDCG@5 0.801 → 0.824)
     */
    fun colorOverlapRatio(other: ProductAttributes): Double {
        val mine = baseColors
        val theirs = other.baseColors
        if (mine.isEmpty() || theirs.isEmpty()) return 0.0
        val shared = mine intersect theirs
        return shared.size.toDouble() / maxOf(mine.size, theirs.size)
    }

    /** 겹치는 큰 색상 이름들 (추천 이유 표시용) */
    fun sharedBaseColors(other: ProductAttributes): Set<String> = baseColors intersect other.baseColors

    /**
     * 이 큰 색상이 상품에서 차지하는 비중 (단색이면 1.0, 투톤 중 하나면 0.5, 없으면 0.0).
     * "이 색 이불"을 찾을 때 단색 상품을 앞세우는 데 쓴다
     */
    fun shareOfBaseColor(color: String): Double =
        if (color in baseColors) 1.0 / baseColors.size else 0.0
}
