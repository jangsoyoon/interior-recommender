package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PersonalRankingTest {

    private fun item(id: String, score: Double): Pair<Product, ScoreBreakdown> =
        Product(ProductId(id), "p-$id", Category("Chairs"), ProductAttributes(), 10) to
            ScoreBreakdown(listOf(ScoreComponent(ScoreKind.STYLE, score, "스타일")))

    private fun ids(items: List<Pair<Product, ScoreBreakdown>>) = items.map { it.first.id.value }

    private fun taste(vararg pairs: Pair<String, Double>) = pairs.associate { (id, v) -> ProductId(id) to v }

    @Test
    fun `취향 점수가 없으면 순서를 그대로 둔다`() {
        val ranked = listOf(item("A", 10.0), item("B", 9.0), item("C", 8.0))

        assertThat(PersonalRanking.reorder(ranked, emptyMap())).isSameAs(ranked)
    }

    @Test
    fun `규칙 점수가 비슷하면 취향에 맞는 상품이 앞으로 오고 이유가 붙는다`() {
        val ranked = listOf(item("A", 10.0), item("B", 9.8), item("C", 5.0))

        val result = PersonalRanking.reorder(ranked, taste("A" to 1.0, "B" to 3.0, "C" to 2.0))

        assertThat(ids(result)).containsExactly("B", "A", "C")
        assertThat(result.first().second.reasons()).contains(PersonalRanking.NOTE)
        assertThat(result.first().second.total()).isEqualTo(9.8)  // 점수는 그대로, 순서만 바뀜
        assertThat(result[1].second.reasons()).doesNotContain(PersonalRanking.NOTE)
    }

    @Test
    fun `규칙 점수 차이가 크면 취향만으로 뒤집지 않는다`() {
        val ranked = listOf(item("A", 10.0), item("B", 2.0), item("C", 0.0))

        val result = PersonalRanking.reorder(ranked, taste("A" to 0.0, "B" to 5.0, "C" to 1.0))

        assertThat(ids(result).first()).isEqualTo("A")
    }

    @Test
    fun `창 밖의 상품은 취향이 아무리 맞아도 창 안으로 들어오지 않는다`() {
        val ranked = (1..5).map { item("P$it", 10.0 - it) }

        val result = PersonalRanking.reorder(ranked, taste("P5" to 100.0, "P1" to 0.0, "P2" to 0.0), window = 3)

        assertThat(ids(result).takeLast(2)).containsExactly("P4", "P5")
    }

    @Test
    fun `취향 점수가 없는 상품은 중립(창 안 평균)으로 본다`() {
        val ranked = listOf(item("A", 10.0), item("B", 10.0), item("C", 10.0))

        val result = PersonalRanking.reorder(ranked, taste("B" to 2.0, "C" to 1.0))

        assertThat(ids(result)).containsExactly("B", "A", "C")  // A(벡터 없음)는 B와 C의 중간
    }
}
