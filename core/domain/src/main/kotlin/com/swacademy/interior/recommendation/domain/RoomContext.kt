package com.swacademy.interior.recommendation.domain

/**
 * 추천에 반영할 사용자 공간의 속성 (공간 사진 분석 결과).
 * 추천 도메인은 분석 도메인(RoomAnalysis)을 모르고, 이 값만 받는다.
 */
class RoomContext(
    val styles: Set<String> = emptySet(),
    /** 큰 색상 이름 (White, Brown 등). 벽·바닥·큰 가구의 주된 색 */
    val colors: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val materials: Set<String> = emptySet(),
    /** 공간 사진의 이미지 벡터 (상품 이미지 임베딩과 같은 모델). 없으면 속성만으로 추천 */
    val imageEmbedding: FloatArray? = null,
    /** 작은 소품(침구·쿠션·커튼)의 포인트 색 */
    val accentColors: Set<String> = emptySet(),
    /** 사진 속 가구들. 지금 방과 분위기 사진의 가구가 같이 들어 있고, 어느 쪽인지는 RoomPiece.source */
    val pieces: List<RoomPiece> = emptyList(),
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

    /**
     * 품목마다 어느 사진의 가구를 따를지 정한 공간.
     * 고른 품목(fromMood)은 분위기 사진의 가구만, 나머지 품목은 지금 방의 가구만 남긴다.
     * 고르지 않은 품목은 분위기 사진에만 있어도 빠진다: 추구미에서 가져오겠다고 한 것만 따라가게.
     * 색·스타일·사진 벡터는 그대로 둔다 (분위기는 이미 두 사진을 섞은 값이다).
     */
    fun followingMoodFor(fromMood: Set<Category>): RoomContext = RoomContext(
        styles = styles,
        colors = colors,
        finishes = finishes,
        materials = materials,
        imageEmbedding = imageEmbedding,
        accentColors = accentColors,
        pieces = pieces.filter { it.source == (if (it.category in fromMood) PieceSource.MOOD else PieceSource.ROOM) },
    )

    /** 분위기 사진에 있는 가구 품목 (사진 속 순서). 화면에서 "추구미에서 가져올" 후보 */
    fun moodCategories(): List<Category> =
        pieces.filter { it.source == PieceSource.MOOD }.map { it.category }.distinct()

    /** 지금 공간 사진에서 찾은 가구들 (원하는 스타일 사진의 가구는 빼고) */
    fun currentPieces(): List<RoomPiece> = pieces.filter { it.source == PieceSource.ROOM }

    /** 사진 속에 이 품목의 가구가 있으면 그 가구 (여러 개면 첫 번째) */
    fun pieceOf(category: Category): RoomPiece? = pieces.firstOrNull { it.category == category }
}

/** 사진 속 가구 하나의 속성 (침대는 원목·Light Wood처럼) */
class RoomPiece(
    val category: Category,
    val colors: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val materials: Set<String> = emptySet(),
    val source: PieceSource = PieceSource.ROOM,
    /** 가구 위치를 잘라 만든 사진 벡터 (상품 이미지 임베딩과 같은 모델). 없으면 null */
    val image: FloatArray? = null,
)

/** 가구가 나온 사진: 지금 방(ROOM) 또는 분위기(추구미) 사진(MOOD) */
enum class PieceSource {
    ROOM, MOOD;

    companion object {
        /** 분석 결과의 source 값 ("room"/"mood"). 이전 분석처럼 값이 없으면 지금 방으로 본다 */
        fun of(value: String?): PieceSource = if (value.equals("mood", ignoreCase = true)) MOOD else ROOM
    }
}
