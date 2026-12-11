package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RoomScoringTest {

    private val scoring = WeightedCompatibilityScoring.default()

    private fun product(id: String, attributes: ProductAttributes, scope: String? = null) =
        Product(ProductId(id), "p-$id", Category("Any"), attributes, reviewCount = 1, scope = scope)

    private val anchor = product("T", ProductAttributes(styles = setOf("Traditional")))

    private val roomLike = ProductAttributes(
        styles = setOf("Farmhouse"), colors = setOf(Color("White")),
        finishes = setOf("Matte"), materials = setOf("Wood"),
    )
    private val room = RoomContext(
        styles = setOf("Farmhouse"), colors = setOf("White", "Brown"),
        finishes = setOf("Matte"), materials = setOf("Wood", "Fabric"),
    )

    @Test
    fun `공간이 없으면 공간 성분은 0이다`() {
        val chair = product("C", ProductAttributes(styles = setOf("Farmhouse"), colors = setOf(Color("White"))))

        val breakdown = scoring.score(anchor, chair, imageSimilarity = 0.0)

        assertThat(breakdown.pointsOf(ScoreKind.ROOM_STYLE) + breakdown.pointsOf(ScoreKind.ROOM_COLOR)).isZero()
    }

    @Test
    fun `공간 스타일과 색을 공유하면 공간 성분 점수와 이유가 붙는다 (기본 배수 1)`() {
        val breakdown = scoring.score(anchor, product("C", roomLike), imageSimilarity = 0.0, room = room)

        // 공간 스타일 3 + 공간 색상 3 + 공간 마감 2 + 공간 소재 1.5
        assertThat(breakdown.total()).isEqualTo(9.5)
        assertThat(breakdown.reasons()).contains("공간 스타일 Farmhouse", "공간 색상 White", "공간 마감 Matte", "공간 소재 Wood")
    }

    @Test
    fun `테이블 린넨은 기준 상품이 있을 때 공간을 반영하지 않는다`() {
        val mat = product("M", roomLike, scope = "table_linens")

        val breakdown = scoring.score(anchor, mat, imageSimilarity = 0.0, room = room)

        assertThat(breakdown.components.map { it.kind }).doesNotContain(
            ScoreKind.ROOM_STYLE, ScoreKind.ROOM_COLOR, ScoreKind.ROOM_FINISH, ScoreKind.ROOM_MATERIAL,
        )
    }

    @Test
    fun `다이닝 가구는 배수 1로 공간을 반영한다`() {
        val chair = product("C", roomLike, scope = "dining_furniture")

        assertThat(scoring.score(anchor, chair, imageSimilarity = 0.0, room = room).total()).isEqualTo(9.5)
    }

    @Test
    fun `기준 상품 없이 공간만 볼 때는 배수 2를 유지한다`() {
        val mat = product("M", roomLike, scope = "table_linens")

        // 공간 스타일 6 + 공간 색상 6 + 공간 마감 4 + 공간 소재 3 (린넨이어도 공간만 보는 흐름에서는 그대로)
        assertThat(scoring.scoreForRoom(mat, room).total()).isEqualTo(19.0)
    }

    @Test
    fun `상품 색 중 일부만 공간에 있으면 그 비율만큼 점수를 준다`() {
        val twoColor = ProductAttributes(colors = setOf(Color("Black"), Color("Walnut", "Brown")))

        assertThat(RoomContext(colors = setOf("White", "Brown")).colorFitOf(twoColor)).isEqualTo(0.5)
    }

    @Test
    fun `사진 속 같은 품목 가구와 마감이 같으면 전부, 소재만 같으면 절반을 더 준다`() {
        val beds = Category("Beds")
        val room = RoomContext(pieces = listOf(RoomPiece(beds, materials = setOf("Wood"), finishes = setOf("Dark Wood"))))
        fun bed(id: String, finish: String?, material: String) = Product(
            ProductId(id), "bed $id", beds,
            ProductAttributes(materials = setOf(material), finishes = setOfNotNull(finish)),
            reviewCount = 1, scope = "bedroom_furniture",
        )

        // 가구 가중치 2 × 공간만 볼 때 배수 2 = 4 (마감 일치), 소재만 일치하면 절반
        val darkWood = scoring.scoreForRoom(bed("D", "Dark Wood", "Wood"), room)
        assertThat(darkWood.pointsOf(ScoreKind.ROOM_PIECE)).isEqualTo(4.0)
        assertThat(darkWood.reasons()).contains("공간 속 가구와 같은 Dark Wood")
        assertThat(scoring.scoreForRoom(bed("L", "Light Wood", "Wood"), room).pointsOf(ScoreKind.ROOM_PIECE)).isEqualTo(2.0)
        assertThat(scoring.scoreForRoom(bed("M", null, "Metal"), room).pointsOf(ScoreKind.ROOM_PIECE)).isZero()
    }

    @Test
    fun `사진 속 가구 점수는 가구에만 주고 다른 품목·소품에는 주지 않는다`() {
        val room = RoomContext(pieces = listOf(
            RoomPiece(Category("Beds"), materials = setOf("Wood"), finishes = setOf("Dark Wood")),
            RoomPiece(Category("Wall Art"), materials = setOf("Wood"), finishes = setOf("Dark Wood")),
        ))
        val woodDesk = Product(ProductId("K"), "desk", Category("Desks"),
            ProductAttributes(materials = setOf("Wood"), finishes = setOf("Dark Wood")), reviewCount = 1, scope = "office_furniture")
        // 분위기 사진 액자와 테두리가 같아도 소품은 점수를 받지 않는다 (캠프파이어 그림이 올라오던 문제)
        val framedArt = Product(ProductId("A"), "art", Category("Wall Art"),
            ProductAttributes(materials = setOf("Wood"), finishes = setOf("Dark Wood")), reviewCount = 1, scope = "decor")

        assertThat(scoring.scoreForRoom(woodDesk, room).pointsOf(ScoreKind.ROOM_PIECE)).isZero()
        assertThat(scoring.scoreForRoom(framedArt, room).pointsOf(ScoreKind.ROOM_PIECE)).isZero()
    }

    @Test
    fun `지금 공간 어울림은 지금 공간 사진 속 가구만 보고 원하는 스타일 가구는 보지 않는다`() {
        val room = RoomContext(
            colors = setOf("Pink"), materials = setOf("Rattan"),
            pieces = listOf(
                RoomPiece(Category("Beds"), colors = setOf("Brown"), finishes = setOf("Light Wood"), materials = setOf("Wood")),
                RoomPiece(Category("Sofas"), colors = setOf("Pink"), materials = setOf("Rattan"), source = PieceSource.MOOD),
            ),
        )
        val woodBrown = product("W", ProductAttributes(colors = setOf(Color("Brown")), finishes = setOf("Light Wood"), materials = setOf("Wood")))
        val rattanPink = product("R", ProductAttributes(colors = setOf(Color("Pink")), materials = setOf("Rattan")))

        // 0.3 × (색 3 × 1/1 + 마감 2 + 소재 1.5) = 1.95
        val fit = scoring.currentRoomFit(woodBrown, room)!!
        assertThat(fit.kind).isEqualTo(ScoreKind.CURRENT_ROOM)
        assertThat(fit.points).isCloseTo(1.95, org.assertj.core.data.Offset.offset(1e-9))
        assertThat(fit.reason).startsWith(WeightedCompatibilityScoring.CURRENT_ROOM_REASON)
        // 분석값(섞인 값)과 원하는 스타일 가구에만 있는 색·소재는 점수가 없다
        assertThat(scoring.currentRoomFit(rattanPink, room)).isNull()
    }

    @Test
    fun `배수가 0이면 지금 공간 어울림을 매기지 않는다`() {
        val off = WeightedCompatibilityScoring(CompatibilityWeights(currentRoomFit = 0.0))
        val room = RoomContext(pieces = listOf(RoomPiece(Category("Beds"), materials = setOf("Wood"))))

        assertThat(off.currentRoomFit(product("W", ProductAttributes(materials = setOf("Wood"))), room)).isNull()
    }
}
