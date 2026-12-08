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

    private fun dining(id: String) =
        Product(ProductId(id), "p-$id", Category("Tables"), ProductAttributes(), reviewCount = 1, scope = "dining_furniture")

    @Test
    fun `학습 벡터 어울림은 10배, 사진 글 투영 어울림은 6배로 더한다`() {
        val chair = dining("C")
        val table = dining("T")

        val learned = scoring.score(chair, table, imageSimilarity = 0.0, pairSimilarity = 0.5, pairKind = PairModelKind.LEARNED)
        val text = scoring.score(chair, table, imageSimilarity = 0.0, pairSimilarity = 0.5, pairKind = PairModelKind.TEXT)

        assertThat(learned.pointsOf(ScoreKind.PAIR_MODEL)).isEqualTo(5.0)
        assertThat(text.pointsOf(ScoreKind.PAIR_MODEL)).isEqualTo(3.0)
    }

    @Test
    fun `다이닝이 아닌 품목에는 어울림 모델을 더하지 않는다`() {
        val bed = Product(ProductId("B"), "bed", Category("Beds"), ProductAttributes(), reviewCount = 1, scope = "bedroom_furniture")
        val nightstand = Product(ProductId("N"), "ns", Category("Nightstands"), ProductAttributes(), reviewCount = 1, scope = "bedroom_furniture")

        val breakdown = scoring.score(bed, nightstand, imageSimilarity = 0.0, pairSimilarity = 1.0)

        assertThat(breakdown.pointsOf(ScoreKind.PAIR_MODEL)).isEqualTo(0.0)
        assertThat(scoring.usesPairModel(bed)).isFalse()
    }
}
