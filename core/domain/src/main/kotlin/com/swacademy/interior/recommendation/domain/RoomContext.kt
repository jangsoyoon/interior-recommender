package com.swacademy.interior.recommendation.domain

/**
 * 추천에 반영할 사용자 공간의 속성 (공간 사진 분석 결과).
 * 추천 도메인은 분석 도메인(RoomAnalysis)을 모르고, 이 값만 받는다.
 */
class RoomContext(
    val styles: Set<String> = emptySet(),
    /** 큰 색상 이름 (White, Brown 등) */
    val colors: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val materials: Set<String> = emptySet(),
    /** 공간 사진의 이미지 벡터 (상품 이미지 임베딩과 같은 모델). 없으면 속성만으로 추천 */
    val imageEmbedding: FloatArray? = null,
) {
    fun hasImage(): Boolean = imageEmbedding != null

    /**
     * 후보 상품의 큰 색상 중 공간에 이미 있는 색의 비율.
     * 공간은 색이 여러 개(벽·바닥·가구)라서, 상품 쪽 색을 기준으로 "얼마나 공간 색에 녹아드는지"를 본다.
     */
    fun colorFitOf(attributes: ProductAttributes): Double {
        val productColors = attributes.colors.map { it.base }.toSet()
        if (productColors.isEmpty() || colors.isEmpty()) return 0.0
        return (productColors intersect colors).size.toDouble() / productColors.size
    }
}
