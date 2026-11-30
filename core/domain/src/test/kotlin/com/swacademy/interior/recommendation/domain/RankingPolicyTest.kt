package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RankingPolicyTest {

    private fun product(id: String, reviewCount: Int) =
        Product(ProductId(id), "p-$id", Category("Chairs"), ProductAttributes(), reviewCount)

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
