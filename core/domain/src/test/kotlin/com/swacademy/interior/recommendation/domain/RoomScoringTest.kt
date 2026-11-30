package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RoomScoringTest {

    private val scoring = WeightedCompatibilityScoring.default()

    private fun product(id: String, attributes: ProductAttributes) =
        Product(ProductId(id), "p-$id", Category("Any"), attributes, reviewCount = 1)

    private val anchor = product("T", ProductAttributes(styles = setOf("Traditional")))

    @Test
    fun `공간이 없으면 공간 성분은 0이다`() {
        val chair = product("C", ProductAttributes(styles = setOf("Farmhouse"), colors = setOf(Color("White"))))

        val breakdown = scoring.score(anchor, chair, imageSimilarity = 0.0)

        assertThat(breakdown.pointsOf(ScoreKind.ROOM_STYLE) + breakdown.pointsOf(ScoreKind.ROOM_COLOR)).isZero()
    }

    @Test
    fun `공간 스타일과 색을 공유하면 공간 성분 점수와 이유가 붙는다`() {
        val chair = product("C", ProductAttributes(
            styles = setOf("Farmhouse"), colors = setOf(Color("White")),
            finishes = setOf("Matte"), materials = setOf("Wood"),
        ))
        val room = RoomContext(
            styles = setOf("Farmhouse"), colors = setOf("White", "Brown"),
            finishes = setOf("Matte"), materials = setOf("Wood", "Fabric"),
        )

        val breakdown = scoring.score(anchor, chair, imageSimilarity = 0.0, room = room)

        // 공간 스타일 1.5 + 공간 색상 1.5 + 공간 마감 1.0 + 공간 소재 0.75
        assertThat(breakdown.total()).isEqualTo(4.75)
        assertThat(breakdown.reasons()).contains("공간 스타일 Farmhouse", "공간 색상 White", "공간 마감 Matte", "공간 소재 Wood")
    }

    @Test
    fun `상품 색 중 일부만 공간에 있으면 그 비율만큼 점수를 준다`() {
        val room = RoomContext(colors = setOf("White", "Brown"))
        val twoColor = ProductAttributes(colors = setOf(Color("Black"), Color("Walnut", "Brown")))

        assertThat(room.colorFitOf(twoColor)).isEqualTo(0.5)
    }
}
