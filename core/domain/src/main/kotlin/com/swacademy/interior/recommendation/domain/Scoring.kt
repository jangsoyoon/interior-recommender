package com.swacademy.interior.recommendation.domain

/** 점수 성분 하나와 그 이유. 점수의 근거를 화면에 그대로 보여 주기 위해 성분을 따로 들고 있는다. */
data class ScoreComponent(val kind: ScoreKind, val points: Double, val reason: String?)

enum class ScoreKind {
    // 기준 상품과의 어울림
    STYLE, IMAGE, COLOR, FINISH, MATERIAL, PRICE, BRAND,

    // 사용자 공간과의 어울림 (공간 사진 분석 결과가 있을 때만)
    ROOM_STYLE, ROOM_COLOR, ROOM_FINISH, ROOM_MATERIAL,
}

class ScoreBreakdown(val components: List<ScoreComponent>) {
    fun total(): Double = components.sumOf { it.points }

    /** reason이 있는 성분만 (가격대 한 단계 차이처럼 화면에 굳이 안 보여 줄 성분은 reason이 null) */
    fun reasons(): List<String> = components.mapNotNull { it.reason }

    fun pointsOf(kind: ScoreKind): Double = components.filter { it.kind == kind }.sumOf { it.points }
}

/** 어울림 점수 전략. 가중치나 규칙을 바꿀 때 이 구현만 교체한다. */
interface ScoringStrategy {
    /**
     * @param imageSimilarity 후보 카테고리 안에서 0~1로 정규화된 기준 상품과의 이미지 유사도
     * @param room 사용자 공간 속성. 없으면 기준 상품과의 어울림만 본다
     */
    fun score(anchor: Product, candidate: Product, imageSimilarity: Double, room: RoomContext? = null): ScoreBreakdown
}

/**
 * 가중치.
 * - 기준 상품 쪽: 사람이 판단한 어울림 평가(기준 20개, 판단 250개)로 정한 값
 * - 공간 쪽: 아직 평가 전. 기준 상품 쪽의 절반으로 시작하고, 다이닝 공간 사진 평가 후 확정한다
 */
data class CompatibilityWeights(
    val style: Double = 3.0,
    val image: Double = 10.0,
    val color: Double = 3.0,
    val finish: Double = 2.0,
    val material: Double = 1.5,
    val price: Double = 1.0,
    val brand: Double = 1.0,
    val roomStyle: Double = 1.5,
    val roomColor: Double = 1.5,
    val roomFinish: Double = 1.0,
    val roomMaterial: Double = 0.75,
)

class WeightedCompatibilityScoring(
    private val weights: CompatibilityWeights = CompatibilityWeights(),
) : ScoringStrategy {

    override fun score(anchor: Product, candidate: Product, imageSimilarity: Double, room: RoomContext?): ScoreBreakdown {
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
            room?.let { addAll(roomComponents(it, c)) }
        }
        return ScoreBreakdown(components)
    }

    /** 공간과의 어울림: 공간 스타일·색·마감·소재를 후보가 얼마나 공유하는지. 이유에는 "공간"을 붙인다 */
    private fun roomComponents(room: RoomContext, c: ProductAttributes): List<ScoreComponent> = buildList {
        (room.styles intersect c.styles).takeIf { it.isNotEmpty() }?.let {
            add(ScoreComponent(ScoreKind.ROOM_STYLE, weights.roomStyle, "공간 스타일 ${it.joinToString("/")}"))
        }
        val colorFit = room.colorFitOf(c)
        if (colorFit > 0.0) {
            val shared = c.colors.map { it.base }.filter { it in room.colors }.distinct()
            add(ScoreComponent(ScoreKind.ROOM_COLOR, weights.roomColor * colorFit, "공간 색상 ${shared.joinToString("/")}"))
        }
        (room.finishes intersect c.finishes).takeIf { it.isNotEmpty() }?.let {
            add(ScoreComponent(ScoreKind.ROOM_FINISH, weights.roomFinish, "공간 마감 ${it.joinToString("/")}"))
        }
        (room.materials intersect c.materials).takeIf { it.isNotEmpty() }?.let {
            add(ScoreComponent(ScoreKind.ROOM_MATERIAL, weights.roomMaterial, "공간 소재 ${it.joinToString("/")}"))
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
        fun default() = WeightedCompatibilityScoring()
    }
}
