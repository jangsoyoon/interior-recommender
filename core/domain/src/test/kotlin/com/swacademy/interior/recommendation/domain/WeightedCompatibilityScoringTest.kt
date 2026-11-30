package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Test

class WeightedCompatibilityScoringTest {

    private val scoring = WeightedCompatibilityScoring.default()

    private fun product(id: String, attributes: ProductAttributes) =
        Product(ProductId(id), "p-$id", Category("Any"), attributes, reviewCount = 1)

    @Test
    fun `공유하는 성분마다 가중치를 더한다`() {
        val table = product("T", ProductAttributes(
            styles = setOf("Traditional"), finishes = setOf("Dark Wood"),
            colors = setOf(Color("Brown"), Color("Black")), materials = setOf("Wood"),
            priceTier = PriceTier.PREMIUM, brand = "East West",
        ))
        val chair = product("C", ProductAttributes(
            styles = setOf("Traditional"), finishes = setOf("Dark Wood"),
            colors = setOf(Color("Black"), Color("Brown")), materials = setOf("Wood"),
            priceTier = PriceTier.PREMIUM, brand = "East West",
        ))

        val breakdown = scoring.score(table, chair, imageSimilarity = 0.9)

        // 스타일 3 + 마감 2 + 색상 3(투톤 일치) + 소재 1.5 + 가격대 1 + 브랜드 1 + 이미지 10×0.9
        assertThat(breakdown.total()).isCloseTo(20.5, within(1e-9))
        assertThat(breakdown.reasons()).contains("색상 Brown/Black (투톤 일치)", "브랜드 East West")
    }

    @Test
    fun `가격대가 한 단계 차이면 절반 점수를 주고 이유는 표시하지 않는다`() {
        val a = product("A", ProductAttributes(priceTier = PriceTier.PREMIUM))
        val b = product("B", ProductAttributes(priceTier = PriceTier.MID_RANGE))

        val breakdown = scoring.score(a, b, imageSimilarity = 0.0)

        assertThat(breakdown.pointsOf(ScoreKind.PRICE)).isEqualTo(0.5)
        assertThat(breakdown.reasons()).isEmpty()
    }

    @Test
    fun `투톤 중 한 색만 맞으면 색상 점수는 절반이다`() {
        val a = product("A", ProductAttributes(colors = setOf(Color("Brown"), Color("Black"))))
        val b = product("B", ProductAttributes(colors = setOf(Color("White"), Color("Brown"))))

        val breakdown = scoring.score(a, b, imageSimilarity = 0.0)

        assertThat(breakdown.pointsOf(ScoreKind.COLOR)).isEqualTo(1.5)
    }
}
