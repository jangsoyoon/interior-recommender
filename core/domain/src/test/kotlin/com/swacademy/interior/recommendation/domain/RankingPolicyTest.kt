package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RankingPolicyTest {

    private fun product(id: String, reviewCount: Int, brand: String? = null, name: String = "p-$id") =
        Product(ProductId(id), name, Category("Chairs"), ProductAttributes(brand = brand), reviewCount)

    private fun ids(products: List<Product>) = products.map { it.id.value }

    @Test
    fun `학습 모델 어울림은 후보 안에서 0~1로 펴고 벡터 없는 후보는 평균으로 채운다`() {
        val a = ProductId("A"); val b = ProductId("B"); val c = ProductId("C"); val missing = ProductId("M")

        val result = RankingPolicy.normalizePairSimilarity(mapOf(a to 0.2, b to 0.6, c to 0.4), listOf(a, b, c, missing))

        assertThat(result[a]).isEqualTo(0.0)
        assertThat(result[b]).isEqualTo(1.0)
        assertThat(result[c]).isCloseTo(0.5, org.assertj.core.api.Assertions.within(1e-9))
        assertThat(result[missing]).isCloseTo(0.5, org.assertj.core.api.Assertions.within(1e-9))
    }

    @Test
    fun `어울림 점수가 모두 같거나 없으면 아예 더하지 않는다`() {
        val a = ProductId("A"); val b = ProductId("B")

        assertThat(RankingPolicy.normalizePairSimilarity(mapOf(a to 0.3, b to 0.3), listOf(a, b))).isEmpty()
        assertThat(RankingPolicy.normalizePairSimilarity(emptyMap(), listOf(a, b))).isEmpty()
    }

    @Test
    fun `같은 브랜드의 같은 이름은 변형으로 보고 하나만 남긴다`() {
        val ranked = listOf(
            product("Z1", 30, "Zinus", "Zinus Becky Wood Platform Bed Frame"),
            product("Z2", 30, "Zinus", "Zinus Becky Wood Platform Bed Frame "),
            product("O1", 30, "Olee", "Olee Sleep Wood Bed"),
        )

        assertThat(ids(RankingPolicy.composeRow(ranked, 3, emptySet()) { it })).containsExactly("Z1", "O1")
    }

    @Test
    fun `브랜드가 없으면 이름이 같아도 다른 상품이다`() {
        val ranked = listOf(product("A", 30, null, "Wood Dining Chair"), product("B", 30, null, "Wood Dining Chair"))

        assertThat(ids(RankingPolicy.composeRow(ranked, 2, emptySet()) { it })).containsExactly("A", "B")
    }

    @Test
    fun `숨은 상품은 줄에 두 개까지만 앞에 두고 나머지는 검증된 상품으로 채운다`() {
        val ranked = listOf(product("H1", 3), product("H2", 3), product("H3", 3), product("P1", 300), product("P2", 300))
        val hidden = setOf(ProductId("H1"), ProductId("H2"), ProductId("H3"))

        assertThat(ids(RankingPolicy.composeRow(ranked, 4, hidden) { it })).containsExactly("H1", "H2", "P1", "P2")
    }

    @Test
    fun `검증된 상품이 모자라면 숨은 상품으로 채우되 같은 브랜드보다 다른 브랜드를 먼저`() {
        val ranked = listOf(
            product("A1", 3, "A"), product("A2", 3, "A"), product("B1", 3, "B"), product("A3", 300, "A"),
        )
        val hidden = setOf(ProductId("A1"), ProductId("A2"), ProductId("B1"))

        // A1·A2(숨은 2개, A브랜드 2개) → B1은 숨은 제한, A3는 브랜드 제한으로 건너뜀
        // → 보충은 숨은 제한만 푼 B1이 먼저, 그래도 모자라서 A3
        assertThat(ids(RankingPolicy.composeRow(ranked, 4, hidden) { it })).containsExactly("A1", "A2", "B1", "A3")
    }

    @Test
    fun `리뷰 많은 상품이 건너뛴 숨은 상품보다 많이 뒤처지면 숨은 상품을 그대로 둔다`() {
        val ranked = listOf(
            product("H1", 3) to 30.0, product("H2", 3) to 29.0, product("H3", 3) to 28.0, product("P1", 300) to 24.0,
        )
        val hidden = setOf(ProductId("H1"), ProductId("H2"), ProductId("H3"))

        // P1(24) < H3(28) × 0.9 = 25.2 → H3를 먼저
        val row = RankingPolicy.composeRow(ranked, 4, hidden, score = { it.second }) { it.first }

        assertThat(row.map { it.first.id.value }).containsExactly("H1", "H2", "H3", "P1")
    }

    @Test
    fun `리뷰 많은 상품이 크게 뒤처지지 않으면 숨은 상품 제한을 지킨다`() {
        val ranked = listOf(
            product("H1", 3) to 30.0, product("H2", 3) to 29.0, product("H3", 3) to 28.0, product("P1", 300) to 26.0,
        )
        val hidden = setOf(ProductId("H1"), ProductId("H2"), ProductId("H3"))

        // P1(26) ≥ 25.2 → P1이 들어가고, 자리가 남으면 H3는 보충으로
        val row = RankingPolicy.composeRow(ranked, 3, hidden, score = { it.second }) { it.first }

        assertThat(row.map { it.first.id.value }).containsExactly("H1", "H2", "P1")
    }

    @Test
    fun `숨은 상품 표시는 줄에서 앞의 두 개에만 붙인다`() {
        val row = listOf(product("H1", 3), product("P1", 300), product("H2", 3), product("H3", 3), product("H4", 3))
        val hidden = setOf(ProductId("H1"), ProductId("H2"), ProductId("H3"), ProductId("H4"))

        assertThat(RankingPolicy.hiddenGemBadges(row, hidden)).containsExactlyInAnyOrder(ProductId("H1"), ProductId("H2"))
    }

    @Test
    fun `이미지 유사도는 카테고리 안에서 0에서 1로 정규화한다`() {
        val raw = mapOf(ProductId("A") to 0.20, ProductId("B") to 0.30, ProductId("C") to 0.25)

        val normalized = RankingPolicy.normalizeImageSimilarity(raw)

        assertThat(normalized[ProductId("A")]).isEqualTo(0.0)
        assertThat(normalized[ProductId("B")]).isEqualTo(1.0)
        assertThat(normalized[ProductId("C")]).isCloseTo(0.5, org.assertj.core.api.Assertions.within(1e-9))
    }

    @Test
    fun `유사도가 모두 같으면 전부 0이다`() {
        val raw = mapOf(ProductId("A") to 0.5, ProductId("B") to 0.5)

        assertThat(RankingPolicy.normalizeImageSimilarity(raw).values).containsOnly(0.0)
    }

    @Test
    fun `숨은 상품은 아마존 평점 수까지 본 인기도로 판정한다`() {
        // 리뷰 1개만 남았지만 아마존 평점은 407개인 인기 이불 커버 (실제 사례)
        val popular = Product(ProductId("R"), "Roore", Category("Duvet Cover Sets"), ProductAttributes(), reviewCount = 1, ratingCount = 407)
        val candidates = listOf(popular, product("A", 1), product("B", 1), product("C", 1), product("D", 1))

        // 분위수 = 1 + (407 - 1) × 0.2 = 82.2 → R은 숨은 상품이 아니다
        assertThat(RankingPolicy.hiddenGemsAmong(candidates)).doesNotContain(ProductId("R"))
        assertThat(popular.popularity()).isEqualTo(407)
    }

    @Test
    fun `리뷰 수 상위 20퍼센트에 들지 않는 상품이 숨은 상품이다`() {
        val candidates = listOf(
            product("A", 1), product("B", 1), product("C", 1), product("D", 1), product("E", 50),
        )

        val hidden = RankingPolicy.hiddenGemsAmong(candidates)

        // 80% 분위수 = 1 + (50 - 1) × 0.2 = 10.8 → 리뷰 1개짜리 4개는 숨은 상품, 50개짜리는 아님
        assertThat(hidden).containsExactlyInAnyOrder(
            ProductId("A"), ProductId("B"), ProductId("C"), ProductId("D"),
        )
    }
}
