package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class CatalogBrowseTest {
    @Test
    fun `가격대는 양 끝을 포함하고, 경계가 있으면 가격 없는 상품은 빠진다`() {
        val range = PriceRange(50_000, 100_000)

        assertThat(range.contains(50_000)).isTrue()
        assertThat(range.contains(100_000)).isTrue()
        assertThat(range.contains(100_001)).isFalse()
        assertThat(range.contains(null)).isFalse()
        assertThat(PriceRange.ANY.contains(null)).isTrue()
        assertThatThrownBy { PriceRange(10, 5) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `정렬 이름은 대소문자·하이픈을 가리지 않고, 모르면 추천순`() {
        assertThat(CatalogSort.of("price-asc")).isEqualTo(CatalogSort.PRICE_ASC)
        assertThat(CatalogSort.of("POPULAR")).isEqualTo(CatalogSort.POPULAR)
        assertThat(CatalogSort.of(null)).isEqualTo(CatalogSort.RECOMMENDED)
        assertThat(CatalogSort.of("이상한값")).isEqualTo(CatalogSort.RECOMMENDED)
    }
}
