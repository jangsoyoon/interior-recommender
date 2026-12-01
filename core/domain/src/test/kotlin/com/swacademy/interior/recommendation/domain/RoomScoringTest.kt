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
}
