package com.swacademy.interior.recommendation.domain

/**
 * 상품 스펙: 상품 설명에서 뽑은 비교용 숫자 (interior-data scripts/extract_specs.py).
 * 쇼핑 도우미가 "수납 더 많은 것", "더 작은 것", "더 밝은 색"을 짐작이 아니라 숫자로 비교하는 데 쓴다.
 * 모르는 값은 null (설명에 없으면 지어내지 않는다)
 */
data class ProductSpec(
    val productId: ProductId,
    val widthCm: Int? = null,
    val depthCm: Int? = null,
    val heightCm: Int? = null,
    val drawers: Int? = null,
    val shelves: Int? = null,
    val doors: Int? = null,
    /** 같은 품목 안에서 수납 정도 0~5 (0 = 수납 없음, 3 = 보통) */
    val storage: Int? = null,
    val seats: Int? = null,
    /** none(완제품) / easy / hard */
    val assembly: String? = null,
    /** 주 표면 밝기 1(흰색) ~ 5(검정) */
    val tone: Int? = null,
    /** 같은 품목 대비 small / medium / large */
    val size: String? = null,
    val highlights: List<String> = emptyList(),
) {
    init {
        require(storage == null || storage in 0..5) { "수납 정도는 0~5 입니다" }
        require(tone == null || tone in 1..5) { "밝기는 1~5 입니다" }
    }

    /** 바닥 면적 (cm²). 가로·깊이를 다 알 때만 */
    fun footprint(): Int? = if (widthCm != null && depthCm != null) widthCm * depthCm else null

    /** 수납 칸 수 (서랍 + 선반 + 문). 하나도 모르면 null */
    fun compartments(): Int? = listOfNotNull(drawers, shelves, doors).takeIf { it.isNotEmpty() }?.sum()

    /** 도우미에게 보여 줄 한 줄 (모르는 값은 뺀다) */
    fun summary(): String = listOfNotNull(
        dimensions(),
        drawers?.let { "서랍 $it" },
        shelves?.let { "선반 $it" },
        doors?.let { "문 $it" },
        storage?.let { "수납 $it/5" },
        seats?.let { "${it}인" },
        assembly?.let { ASSEMBLY_KO[it] },
        tone?.let { "밝기 $it/5(1=밝음)" },
        size?.let { SIZE_KO[it] },
    ).joinToString(" · ")

    fun dimensions(): String? =
        if (widthCm == null && depthCm == null && heightCm == null) null
        else "가로${widthCm ?: "?"}×깊이${depthCm ?: "?"}×높이${heightCm ?: "?"}cm"

    companion object {
        private val ASSEMBLY_KO = mapOf("none" to "완제품", "easy" to "조립 쉬움", "hard" to "조립 어려움")
        private val SIZE_KO = mapOf("small" to "작은 편", "medium" to "보통 크기", "large" to "큰 편")
    }
}
