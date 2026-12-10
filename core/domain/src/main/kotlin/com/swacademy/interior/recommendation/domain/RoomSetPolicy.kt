package com.swacademy.interior.recommendation.domain

/**
 * 사진 한 장으로 한 세트를 만들 때, 세트의 중심이 될 가구 품목을 고르는 규칙.
 * 중심 가구를 먼저 공간에 맞춰 고르고, 나머지 품목은 그 가구와 공간 모두에 어울리게 붙인다.
 */
object RoomSetPolicy {
    /** 중심이 되기 좋은 순서. 방에서 가장 크고, 다른 가구의 기준이 되는 것부터 */
    val CENTER_PRIORITY: List<Category> = listOf("Beds", "Tables", "Desks", "Dressers", "Bookcases")
        .map(::Category)

    /**
     * 1. 사진 속에 있는 가구 중 우선순위가 가장 높은 품목 (침실 사진이면 침대)
     * 2. 사진에서 못 찾으면 카탈로그에서 우선순위가 가장 높은 품목
     * 3. 그것도 없으면 기준 품목 중 첫 번째
     * @param anchors 카탈로그에서 기준 상품이 될 수 있는(함께 추천할 품목이 정의된) 품목들
     */
    fun centerCategoryOf(room: RoomContext, anchors: List<Category>): Category? {
        val inPhoto = room.pieces.map { it.category }.toSet()
        return CENTER_PRIORITY.firstOrNull { it in anchors && it in inPhoto }
            ?: room.pieces.map { it.category }.firstOrNull { it in anchors }
            ?: CENTER_PRIORITY.firstOrNull { it in anchors }
            ?: anchors.firstOrNull()
    }

    /**
     * 중심 가구를 정한 뒤 나머지 품목을 보여 줄 순서: 그 중심 가구와 먼저 사는 짝(FURNITURE_PRIORITY)부터,
     * 나머지는 받은 순서 그대로 (추구미 사진 속 순서)
     */
    fun orderAround(center: Category, categories: List<Category>): List<Category> {
        val priority = FURNITURE_PRIORITY[center].orEmpty()
        val rest = categories.filterNot { it == center }
        return priority.filter { it in rest } + rest.filterNot { it in priority }
    }

    /** 세트 기본 크기 (중심 가구 포함). 한눈에 보이는 세트가 되게 가구 위주로 5~6개 */
    const val DEFAULT_SIZE = 6

    /** 둘 중 하나만 사는 품목 묶음. 세트에는 묶음마다 점수가 가장 높은 하나만 넣는다 */
    val INTERCHANGEABLE: List<Set<Category>> = listOf(
        setOf("Comforter Sets", "Duvet Cover Sets", "Quilt Sets").map(::Category).toSet(),
    )

    /**
     * 중심 가구별로 세트에 먼저 넣을 가구 (함께 산 비율이 높은 짝부터). 목록에 없는 가구는 점수 순으로 뒤에 붙는다.
     * 근거: interior-data 아마존 리뷰에서 중심 가구를 산 사용자 중 그 가구도 산 비율 (학습 사용자 / 전체 리뷰)
     *  - 침대: 서랍장 25.3% / 1.8%, 협탁 23.5% / 1.6%, 화장대 — / 0.7%
     *    서랍장과 협탁은 거의 같아, 디자이너 배치 데이터(3D-FRONT)에서 침실에 가장 많이 놓인 협탁을 앞에 둔다
     *  - 책상: 의자 54.9% / 5.7%, 책장 — / 2.6%
     *  - 식탁: 의자 43.1%, 벤치 6.7% (식탁·의자 세트는 식탁이 이미 들어 있어 뺀다)
     * 품목 짝 목록(complements.csv)의 리프트 순서와는 다르다: 리프트는 드물지만 강한 짝(식탁 → 벤치)을 앞세우고,
     * 세트에는 가장 흔한 짝이 먼저 와야 해서 함께 산 비율을 쓴다
     */
    val FURNITURE_PRIORITY: Map<Category, List<Category>> = mapOf(
        "Beds" to listOf("Nightstands", "Dressers", "Vanities"),
        "Desks" to listOf("Desk Chairs", "Bookcases"),
        "Tables" to listOf("Chairs", "Table Benches"),
    ).map { (center, targets) -> Category(center) to targets.map(::Category) }.toMap()

    private const val BEDDING = "bedding"
    private const val MAX_BEDDING = 1

    /**
     * 품목별 1위들(pieces)에서 세트에 넣을 것과 "더 보기"로 넘길 것을 나눈다.
     *  - wanted 를 주면 그 품목만, 그 순서대로 (사용자가 고른 품목이라 크기·대체 묶음 규칙을 적용하지 않는다)
     *  - 아니면: 대체 묶음은 하나만 → 가구 → 침구 1개 → 나머지(소품·조명·식기 등) 순으로 size - 1 칸을 채운다
     *    가구는 FURNITURE_PRIORITY 순서 먼저, 나머지 가구와 다른 단계는 점수 순.
     *    품목마다 점수 크기가 달라 단계를 건너 점수로 줄 세우지는 않는다
     * @param center 중심 가구 품목 (가구 우선순위를 고른다)
     * @param size 중심 가구를 포함한 세트 크기
     */
    fun <T> composeSet(
        pieces: List<T>,
        center: Category,
        size: Int,
        wanted: List<Category>?,
        category: (T) -> Category,
        scope: (T) -> String?,
        score: (T) -> Double,
    ): SetComposition<T> {
        if (!wanted.isNullOrEmpty()) {
            val chosen = wanted.mapNotNull { c -> pieces.firstOrNull { category(it) == c } }
            return SetComposition(chosen, pieces.filterNot { it in chosen })
        }

        val representatives = pieces.filter { piece ->
            val group = INTERCHANGEABLE.firstOrNull { category(piece) in it } ?: return@filter true
            pieces.filter { category(it) in group }.maxBy(score) === piece
        }
        val byScore = compareByDescending(score)
        val priority = FURNITURE_PRIORITY[center].orEmpty()
        val rank = { piece: T -> priority.indexOf(category(piece)).let { if (it < 0) priority.size else it } }
        val furniture = representatives.filter { scope(it)?.endsWith("_furniture") == true }
            .sortedWith(compareBy(rank).then(byScore))
        val bedding = representatives.filter { scope(it) == BEDDING }.sortedWith(byScore).take(MAX_BEDDING)
        val others = representatives.filter { it !in furniture && scope(it) != BEDDING }.sortedWith(byScore)

        val chosen = (furniture + bedding + others).take((size - 1).coerceAtLeast(0))
        return SetComposition(chosen, pieces.filterNot { it in chosen })
    }
}

/** @param pieces 세트에 넣을 것 (보여 줄 순서), @param more 나머지 품목 (원래 순서, "더 보기") */
class SetComposition<T>(val pieces: List<T>, val more: List<T>)
