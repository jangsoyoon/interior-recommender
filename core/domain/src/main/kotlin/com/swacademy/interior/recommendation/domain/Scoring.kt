package com.swacademy.interior.recommendation.domain

/** 점수 성분 하나와 그 이유. 점수의 근거를 화면에 그대로 보여 주기 위해 성분을 따로 들고 있는다. */
data class ScoreComponent(val kind: ScoreKind, val points: Double, val reason: String?)

enum class ScoreKind {
    // 기준 상품과의 어울림
    STYLE, IMAGE, COLOR, FINISH, MATERIAL, PRICE, BRAND,

    // 사용자 공간과의 어울림 (공간 사진 분석 결과가 있을 때만)
    ROOM_STYLE, ROOM_COLOR, ROOM_FINISH, ROOM_MATERIAL, ROOM_IMAGE,

    // 사진 속 같은 품목 가구와 소재·마감이 같은지 (원목 침대 방 → 원목 침대)
    ROOM_PIECE,

    // 원하는 스타일 사진 속 가구와 닮은 상품이 지금 공간 가구들과도 색·마감·소재가 맞는지 (보조 점수)
    CURRENT_ROOM,

    // 학습 모델(SPiKE)이 본 기준 상품 ↔ 후보의 어울림 (다이닝 상품 → 상품에서만, 평가로 확인한 곳)
    PAIR_MODEL,

    // 회원 취향(SPiKE) 때문에 앞으로 온 상품의 이유 표시. 점수는 0 (순서는 PersonalRanking 이 바꾼다)
    TASTE,

    // 아이 방·아기 방에 맞는 전용 상품 (AudiencePolicy)
    AUDIENCE,
}

class ScoreBreakdown(val components: List<ScoreComponent>) {
    fun total(): Double = components.sumOf { it.points }

    /** reason이 있는 성분만 (가격대 한 단계 차이처럼 화면에 굳이 안 보여 줄 성분은 reason이 null) */
    fun reasons(): List<String> = components.mapNotNull { it.reason }

    fun pointsOf(kind: ScoreKind): Double = components.filter { it.kind == kind }.sumOf { it.points }

    /** 성분 하나를 더한다 (점수와 이유 모두) */
    fun with(component: ScoreComponent): ScoreBreakdown = ScoreBreakdown(components + component)

    /** 점수는 그대로 두고 이유만 하나 더한다 */
    fun withNote(kind: ScoreKind, reason: String): ScoreBreakdown = ScoreBreakdown(components + ScoreComponent(kind, 0.0, reason))
}

/**
 * 기준 상품 ↔ 후보 어울림 벡터의 종류. 평가에서 맞는 비중이 달라 따로 둔다.
 *  - LEARNED: 리뷰·구매로 학습한 상품 벡터 (학습 때 본 상품만 있다)
 *  - TEXT: 상품 사진으로 쓴 글을 학습 공간에 투영한 벡터 (처음 보는 상품도 만들 수 있다)
 */
enum class PairModelKind { LEARNED, TEXT }

/** 어울림 점수 전략. 가중치나 규칙을 바꿀 때 이 구현만 교체한다. */
interface ScoringStrategy {
    /** 이 규칙의 버전. 추천 응답과 행동 기록에 남겨서 버전별 성과를 비교한다 */
    val version: String

    /** 이 기준 상품에 학습 모델 어울림(PAIR_MODEL)을 쓰는지. 안 쓰면 굳이 계산하지 않는다 */
    fun usesPairModel(anchor: Product): Boolean = false

    /**
     * @param imageSimilarity 후보 카테고리 안에서 0~1로 정규화된 기준 상품과의 이미지 유사도
     * @param room 사용자 공간 속성. 없으면 기준 상품과의 어울림만 본다
     * @param pairSimilarity 후보 카테고리 안에서 0~1로 정규화된 학습 모델 어울림 (안 쓰면 null)
     * @param pairKind pairSimilarity 를 어떤 벡터로 매겼는지 (종류마다 비중이 다르다)
     */
    fun score(
        anchor: Product,
        candidate: Product,
        imageSimilarity: Double,
        room: RoomContext? = null,
        pairSimilarity: Double? = null,
        pairKind: PairModelKind = PairModelKind.LEARNED,
    ): ScoreBreakdown

    /**
     * 기준 상품 없이 공간만 보고 매기는 점수 (사진으로 시작할 때 첫 가구를 고르는 단계)
     * @param roomImageSimilarity 후보 카테고리 안에서 0~1로 정규화한 공간 사진과의 이미지 유사도
     */
    fun scoreForRoom(candidate: Product, room: RoomContext, roomImageSimilarity: Double = 0.0): ScoreBreakdown

    /**
     * 사진 속 가구 하나와 비슷한 상품 (추구미 사진의 + 버튼). 기준이 상품이 아니라 사진 속 가구다
     * @param pieceImageSimilarity 후보 품목 안에서 0~1로 정규화한, 가구를 잘라낸 사진과 상품 사진의 유사도
     */
    fun scoreForPiece(candidate: Product, piece: RoomPiece, pieceImageSimilarity: Double = 0.0): ScoreBreakdown

    /**
     * 원하는 스타일 사진 속 가구와 닮은 상품이 지금 공간과도 어울리는지 (보조 점수, 없으면 null).
     * 공간 분석값(색·스타일·사진 벡터)은 두 사진을 섞은 값이라 쓰지 않고, 지금 공간 사진에서 찾은 가구만 본다
     */
    fun currentRoomFit(candidate: Product, room: RoomContext): ScoreComponent? = null
}

/**
 * 가중치. 사람이 판단한 평가로 정했다.
 *
 * 기준 상품 쪽: 어울림 평가 (기준 20개, 판단 250개) → NDCG@5 0.824
 *
 * 공간 쪽 (room* 는 배수 1 기준 = 기준 상품 쪽과 같은 무게):
 *  - 1차 평가 (Qwen 태그·Qwen 공간 분석): 하나의 배수로 0 → 2까지 오를수록 좋아져 2배로 정함 (0.566 → 0.748)
 *  - 2차 평가 (Claude 태그·Claude 공간 분석, 같은 라벨): 배수 2가 가장 나쁨 (0.698, 공간 무시 0.789).
 *    품목별로 갈림: 의자 0 → 1.0에서 0.74 → 0.85 (최고), 테이블 매트 0 → 2.0에서 0.84 → 0.56 (계속 하락).
 *    두 평가 모두 "가구는 공간을 반영하면 좋아지고, 천 소품은 아니다"로 방향이 같아 묶음별 배수로 나눴다.
 *  - 측정한 묶음만 바꾸고(가구 1.0, 테이블 린넨 0), 측정 안 한 묶음은 기본 1.0 (2.0이 강하다는 것만 확인됨).
 *    과제 10개라 방향성 근거다
 *  - 기준 상품 없이 공간만 보는 흐름(이 방에 어울리는 침대, 이불 색)은 상황이 달라 이전 값(배수 2)을 유지하고
 *    방 꾸미기 데이터로 따로 확인한다
 */
data class CompatibilityWeights(
    val style: Double = 3.0,
    val image: Double = 10.0,
    val color: Double = 3.0,
    val finish: Double = 2.0,
    val material: Double = 1.5,
    val price: Double = 1.0,
    val brand: Double = 1.0,
    val roomStyle: Double = 3.0,
    val roomColor: Double = 3.0,
    val roomFinish: Double = 2.0,
    val roomMaterial: Double = 1.5,
    /** 기준 상품이 있는 추천에서 후보 묶음별 공간 배수. 없는 묶음은 defaultRoomScale */
    val roomScaleByScope: Map<String, Double> = mapOf(
        "dining_furniture" to 1.0,
        "table_linens" to 0.0,
    ),
    val defaultRoomScale: Double = 1.0,
    /** 기준 상품 없이 공간만 볼 때의 배수 (이전 값 유지) */
    val roomOnlyScale: Double = 2.0,
    /**
     * 공간 사진 ↔ 상품 사진 이미지 유사도. 기준 상품 없는 흐름(이 방에 어울리는 침대, 이불 색)에서만 쓴다.
     * 방 꾸미기 공간 평가 (침실 사진 5장 + 분위기 5쌍, 과제 30개, 판단 415개):
     *  - 이 흐름의 순위는 roomImage ÷ roomOnlyScale 비율 하나로 정해진다 (공간 성분이 모두 roomOnlyScale배)
     *  - 10 → 15: NDCG@5 0.682 → 0.701, 다섯 묶음 모두 같거나 나아짐 (차이는 우연 범위 안, 방향성 근거)
     *  - 낮추면 확실히 나빠짐: 5일 때 −0.077, 0일 때 −0.147 (95% 구간이 0을 넘지 않음). 사진만 쓰는 것도 −0.088
     */
    val roomImage: Double = 15.0,
    /**
     * 사진 속 같은 품목 가구와 마감이 같으면 전부, 소재만 같으면 절반. 기준 상품 없는 흐름에서만, roomOnlyScale 배.
     * 방 꾸미기 공간 평가 (침대 과제 10개, 판단 141개, 가구별 속성이 들어간 Claude 분석, roomImage 15·roomOnlyScale 2 고정):
     *  - NDCG@5: 0 → 0.753, 1 → 0.764, 2 → 0.798, 4 → 0.799
     *  - 정제된 추천 후보만 남기면 0 → 0.792, 2 → 0.813 (+0.021, 95% 구간 +0.000 ~ +0.043)
     *  - 0에서 2로 올리면 좋아지고, 2와 4는 거의 같아 더 올릴 근거가 없다 → 2
     */
    val roomPiece: Double = 2.0,
    /**
     * 학습 모델(SPiKE) 상품 벡터의 어울림 (기준 상품 ↔ 후보 코사인, 후보 품목 안 0~1). 기준 상품이 있는 추천에서만.
     * 다이닝 상품 → 상품 평가 (2026-12-07, 사람 라벨 45과제, 서비스만 0.790):
     *  - 리뷰로 학습한 벡터: ×6 +0.023, ×10 +0.043 → 10
     *  - 의자 → 식탁 (9과제): 서비스 0.825, ×6 0.810, ×10 0.808 → ×10으로 올려도 더 내려가지 않음
     *  - 방 꾸미기 상품 → 상품 (Claude 대리 라벨 28과제): ×3/6/10 모두 +0.005 이하 → 켜지 않음
     *  - 공간 사진 기준(침실·책상), 방 사진으로 만든 사용자 벡터: 효과 없음 → 공간만 보는 흐름에는 쓰지 않음
     */
    val pairModel: Double = 10.0,
    /**
     * 사진 글 투영 벡터의 어울림 (학습 벡터가 없는 새 상품이 많을 때 SpikeTasteAdapter 가 대신 고른다).
     * 같은 45과제, 3회 생성 평균: ×6 +0.022 (95% 구간 +0.004 ~ +0.039), ×10 +0.023 (구간 아래 끝 0) → 6
     *  - 학습에서 뺀 200개(처음 보는 상품)로도 ×6 +0.025, 태그 글보다 +0.039. 의자 → 식탁 0.83 (내려가지 않음)
     */
    val pairModelText: Double = 6.0,
    /** 학습 모델 어울림을 쓰는 품목 묶음. 기준 상품과 후보가 모두 여기 속할 때만 (효과를 확인한 다이닝) */
    val pairModelScopes: Set<String> = setOf("dining_furniture", "tableware", "table_linens"),
    /**
     * "+ 비슷한 상품"에서 색·마감·소재에 곱하는 배수. 사진이 주인공이고 태그는 비슷할 때 가르는 정도.
     * 비슷한 상품 평가: 사진만 0.842 / 0.707, 서비스(사진 + 태그 전부) 0.688 / 0.595 → 태그가 순위를 흐렸다
     */
    val pieceTagScale: Double = 0.1,
    /**
     * 원하는 스타일 사진의 + 목록에서 지금 공간 가구와의 색·마감·소재 어울림에 곱하는 배수.
     * 공간 쪽 가중치(roomColor 3 + roomFinish 2 + roomMaterial 1.5 = 최대 6.5)에 곱해서 더한다.
     * 사진 유사도(최대 image 10)가 주인공이고 이건 비슷한 후보끼리 가르는 정도 (0.3이면 최대 약 2점).
     * 원하는 스타일 사진은 지금과 다르게 바꾸고 싶어서 올리는 경우가 많아 세게 주지 않는다. 0이면 끈다
     *
     * 평가 (2026-12-12, 침실 5쌍 · 과제 26개 · 판단 291개, Claude 대리 라벨, eval_moodfit.py):
     *  - 둘 다(닮음+어울림) NDCG@5: 0 → 0.734, 0.15 → 0.778, 0.3 → 0.781, 0.5 → 0.758, 0.8 → 0.740, 1.2 → 0.701
     *  - 0.3 은 배수 0 대비 +0.047 (95% 구간 +0.014 ~ +0.082). 닮음도 0.652 → 0.688 로 떨어지지 않았다
     *  - 0.5 부터 닮음이 떨어지고(0.628, 1.2 에서 0.530) 둘 다도 내려간다 → 0.3
     */
    val currentRoomFit: Double = 0.3,
) {
    fun roomScaleFor(scope: String?): Double = scope?.let { roomScaleByScope[it] } ?: defaultRoomScale

    fun pairModelWeightFor(anchorScope: String?, candidateScope: String?, kind: PairModelKind = PairModelKind.LEARNED): Double {
        if (anchorScope !in pairModelScopes || candidateScope !in pairModelScopes) return 0.0
        return when (kind) {
            PairModelKind.LEARNED -> pairModel
            PairModelKind.TEXT -> pairModelText
        }
    }
}

class WeightedCompatibilityScoring(
    private val weights: CompatibilityWeights = CompatibilityWeights(),
    override val version: String = VERSION,
) : ScoringStrategy {

    override fun usesPairModel(anchor: Product): Boolean =
        (weights.pairModel > 0.0 || weights.pairModelText > 0.0) && anchor.scope in weights.pairModelScopes

    override fun score(
        anchor: Product,
        candidate: Product,
        imageSimilarity: Double,
        room: RoomContext?,
        pairSimilarity: Double?,
        pairKind: PairModelKind,
    ): ScoreBreakdown {
        val a = anchor.attributes
        val c = candidate.attributes

        val components = buildList {
            a.sharedStyles(c).takeIf { it.isNotEmpty() }?.let {
                add(ScoreComponent(ScoreKind.STYLE, weights.style, "스타일 ${it.joinToString("/")}"))
            }
            a.sharedFinishes(c).takeIf { it.isNotEmpty() }?.let {
                add(ScoreComponent(ScoreKind.FINISH, weights.finish, "마감 ${it.joinToString("/")}"))
            }
            colorComponent(a, c)?.let { add(it) }
            a.sharedMaterials(c).takeIf { it.isNotEmpty() }?.let {
                add(ScoreComponent(ScoreKind.MATERIAL, weights.material, "소재 ${it.joinToString("/")}"))
            }
            priceComponent(a, c)?.let { add(it) }
            if (a.isSameBrandAs(c)) {
                add(ScoreComponent(ScoreKind.BRAND, weights.brand, "브랜드 ${a.brand}"))
            }
            if (imageSimilarity > 0.0) {
                add(ScoreComponent(ScoreKind.IMAGE, weights.image * imageSimilarity, "이미지 유사 %.2f".format(imageSimilarity)))
            }
            room?.let { addAll(roomComponents(it, c, weights.roomScaleFor(candidate.scope))) }
            val pairWeight = weights.pairModelWeightFor(anchor.scope, candidate.scope, pairKind)
            if (pairWeight > 0.0 && pairSimilarity != null && pairSimilarity > 0.0) {
                add(ScoreComponent(ScoreKind.PAIR_MODEL, pairWeight * pairSimilarity, "함께 고르는 조합 %.2f".format(pairSimilarity)))
            }
        }
        return ScoreBreakdown(components)
    }

    override fun scoreForRoom(candidate: Product, room: RoomContext, roomImageSimilarity: Double): ScoreBreakdown =
        ScoreBreakdown(buildList {
            addAll(roomComponents(room, candidate.attributes, weights.roomOnlyScale))
            if (roomImageSimilarity > 0.0) {
                add(ScoreComponent(ScoreKind.ROOM_IMAGE, weights.roomImage * roomImageSimilarity,
                    "공간 사진과 유사 %.2f".format(roomImageSimilarity)))
            }
            pieceComponent(candidate, room)?.let { add(it) }
        })

    /**
     * 사진 속 가구와 비슷한 상품 (사진 인식·검색. 어울림 추천이 아니다).
     *  - 사진이 주인공: 이미지 10. 메시 의자인지 벨벳 의자인지 같은 종류 차이는 태그에 없고 사진에는 있다
     *  - 색·마감·소재는 pieceTagScale(0.1) 배로만 더해, 사진 점수가 비슷할 때 가르는 정도로 쓴다
     *  - 비슷한 상품 평가 (2026-12-04): 사진만 0.842 / 0.707 > 서비스(태그 전부) 0.688 / 0.595, SPiKE 효과 없음
     *  - 스타일·가격·브랜드는 사진 속 가구에서 알 수 없어 보지 않는다
     */
    override fun scoreForPiece(candidate: Product, piece: RoomPiece, pieceImageSimilarity: Double): ScoreBreakdown =
        ScoreBreakdown(buildList {
            val c = candidate.attributes
            if (pieceImageSimilarity > 0.0) {
                add(ScoreComponent(ScoreKind.IMAGE, weights.image * pieceImageSimilarity,
                    "사진 속 가구와 유사 %.2f".format(pieceImageSimilarity)))
            }
            val tag = weights.pieceTagScale
            val sharedColors = c.colors.map { it.base }.filter { it in piece.colors }.distinct()
            if (sharedColors.isNotEmpty() && piece.colors.isNotEmpty()) {
                add(ScoreComponent(ScoreKind.COLOR, tag * weights.color * sharedColors.size / piece.colors.size,
                    "같은 색 ${sharedColors.joinToString("/")}"))
            }
            (piece.finishes intersect c.finishes).takeIf { it.isNotEmpty() }?.let {
                add(ScoreComponent(ScoreKind.FINISH, tag * weights.finish, "같은 마감 ${it.joinToString("/")}"))
            }
            (piece.materials intersect c.materials).takeIf { it.isNotEmpty() }?.let {
                add(ScoreComponent(ScoreKind.MATERIAL, tag * weights.material, "같은 소재 ${it.joinToString("/")}"))
            }
        })

    /**
     * 지금 공간 사진 속 가구들(다른 품목 포함)과 색·마감·소재를 얼마나 나누는지.
     *  - 색: 후보 큰 색 중 공간 가구에 있는 색의 비율
     *  - 마감·소재: 하나라도 같으면
     * 지금 공간 가구가 없거나(이전 분석) 겹치는 게 없으면 null
     */
    override fun currentRoomFit(candidate: Product, room: RoomContext): ScoreComponent? {
        if (weights.currentRoomFit <= 0.0) return null
        val current = room.currentPieces()
        if (current.isEmpty()) return null
        val c = candidate.attributes
        val roomColors = current.flatMap { it.colors }.toSet()
        val candidateColors = c.colors.map { it.base }.toSet()
        val sharedColors = candidateColors intersect roomColors
        val sharedFinishes = current.flatMap { it.finishes }.toSet() intersect c.finishes
        val sharedMaterials = current.flatMap { it.materials }.toSet() intersect c.materials
        val points = weights.currentRoomFit * (
            (if (candidateColors.isEmpty()) 0.0 else weights.roomColor * sharedColors.size / candidateColors.size) +
                (if (sharedFinishes.isEmpty()) 0.0 else weights.roomFinish) +
                (if (sharedMaterials.isEmpty()) 0.0 else weights.roomMaterial)
            )
        if (points <= 0.0) return null
        val shared = (sharedFinishes + sharedMaterials + sharedColors).take(3)
        return ScoreComponent(ScoreKind.CURRENT_ROOM, points, "$CURRENT_ROOM_REASON ${shared.joinToString("/")}")
    }

    /**
     * 사진 속 같은 품목 가구와의 어울림. 가구 묶음(scope 가 _furniture)에만 적용한다.
     *  - 마감이 같으면 전부, 소재만 같으면 절반: 거의 모든 원목 침대가 Wood 를 공유해서 소재만으로는 구분이 안 됐다.
     *    짙은 원목 침대 사진이면 Dark Wood 침대가 앞서야 한다
     *  - 소품(벽 장식·러그)에는 적용하지 않는다: 분위기 사진 속 액자 테두리와 상품 테두리를 비교해
     *    캠프파이어 그림이 다시 올라왔다. 근거가 된 평가도 침대(원목 침대 방 → 원목 침대)다
     */
    private fun pieceComponent(candidate: Product, room: RoomContext): ScoreComponent? {
        if (candidate.scope?.endsWith("_furniture") != true) return null
        val piece = room.pieceOf(candidate.category) ?: return null
        val finishes = piece.finishes intersect candidate.attributes.finishes
        val materials = piece.materials intersect candidate.attributes.materials
        val share = when {
            finishes.isNotEmpty() -> 1.0
            materials.isNotEmpty() -> 0.5
            else -> return null
        }
        return ScoreComponent(ScoreKind.ROOM_PIECE, weights.roomPiece * weights.roomOnlyScale * share,
            "공간 속 가구와 같은 ${(finishes.ifEmpty { materials }).joinToString("/")}")
    }

    /**
     * 공간과의 어울림: 공간 스타일·색·마감·소재를 후보가 얼마나 공유하는지. 이유에는 "공간"을 붙인다.
     * 배수가 0이면 공간 성분을 아예 넣지 않는다 (화면에 0점짜리 이유가 보이지 않게)
     */
    private fun roomComponents(room: RoomContext, c: ProductAttributes, scale: Double): List<ScoreComponent> = buildList {
        if (scale <= 0.0) return@buildList
        (room.styles intersect c.styles).takeIf { it.isNotEmpty() }?.let {
            add(ScoreComponent(ScoreKind.ROOM_STYLE, weights.roomStyle * scale, "공간 스타일 ${it.joinToString("/")}"))
        }
        val colorFit = room.colorFitOf(c)
        if (colorFit > 0.0) {
            val shared = c.colors.map { it.base }.filter { it in room.colors }.distinct()
            add(ScoreComponent(ScoreKind.ROOM_COLOR, weights.roomColor * scale * colorFit, "공간 색상 ${shared.joinToString("/")}"))
        }
        (room.finishes intersect c.finishes).takeIf { it.isNotEmpty() }?.let {
            add(ScoreComponent(ScoreKind.ROOM_FINISH, weights.roomFinish * scale, "공간 마감 ${it.joinToString("/")}"))
        }
        (room.materials intersect c.materials).takeIf { it.isNotEmpty() }?.let {
            add(ScoreComponent(ScoreKind.ROOM_MATERIAL, weights.roomMaterial * scale, "공간 소재 ${it.joinToString("/")}"))
        }
    }

    /** 색상: 큰 색상 기준 겹치는 비율만큼. 투톤 두 색이 모두 맞으면 "(투톤 일치)" 표시 */
    private fun colorComponent(a: ProductAttributes, c: ProductAttributes): ScoreComponent? {
        val ratio = a.colorOverlapRatio(c)
        if (ratio <= 0.0) return null
        val shared = a.sharedBaseColors(c)
        val twoTone = if (shared.size >= 2) " (투톤 일치)" else ""
        return ScoreComponent(ScoreKind.COLOR, weights.color * ratio, "색상 ${shared.joinToString("/")}$twoTone")
    }

    /** 가격대: 같으면 가중치 전부, 한 단계 차이면 절반(화면에는 표시하지 않음), 그 외 0 */
    private fun priceComponent(a: ProductAttributes, c: ProductAttributes): ScoreComponent? =
        when (a.priceDistanceTo(c)) {
            0 -> ScoreComponent(ScoreKind.PRICE, weights.price, "같은 가격대(${a.priceTier})")
            1 -> ScoreComponent(ScoreKind.PRICE, weights.price * 0.5, null)
            else -> null
        }

    companion object {
        /** 가중치를 바꾸면 버전도 바꾼다 (행동 기록에서 버전별 성과를 나눠 본다) */
        const val VERSION = "rules-20261212-pair10-text6-room03"

        /** 화면은 이 말로 시작하는 이유가 있으면 "내 공간과도 어울려요" 표시를 붙인다 */
        const val CURRENT_ROOM_REASON = "내 공간 가구와 같은"

        fun default() = WeightedCompatibilityScoring()
    }
}
