package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ProductAttributesTest {

    private val brown = Color("Brown")
    private val black = Color("Black")
    private val white = Color("White")
    private val walnut = Color("Walnut", base = "Brown")

    @Test
    fun `투톤끼리 두 색이 모두 겹치면 비율은 1이다`() {
        val table = ProductAttributes(colors = setOf(brown, black))
        val chair = ProductAttributes(colors = setOf(black, brown))

        assertThat(table.colorOverlapRatio(chair)).isEqualTo(1.0)
    }

    @Test
    fun `투톤 중 한 색만 겹치면 비율은 절반이다`() {
        val table = ProductAttributes(colors = setOf(brown, black))
        val chair = ProductAttributes(colors = setOf(white, brown))

        assertThat(table.colorOverlapRatio(chair)).isEqualTo(0.5)
    }

    @Test
    fun `세부 색상은 큰 색상 기준으로 비교한다`() {
        val table = ProductAttributes(colors = setOf(walnut))
        val chair = ProductAttributes(colors = setOf(brown))

        assertThat(table.colorOverlapRatio(chair)).isEqualTo(1.0)
    }

    @Test
    fun `한쪽이라도 색이 없으면 0이다`() {
        val table = ProductAttributes(colors = setOf(brown))
        val chair = ProductAttributes()

        assertThat(table.colorOverlapRatio(chair)).isEqualTo(0.0)
    }

    @Test
    fun `같은 스타일이 하나라도 있으면 공유한다`() {
        val a = ProductAttributes(styles = setOf("Traditional", "Farmhouse"))
        val b = ProductAttributes(styles = setOf("Farmhouse"))

        assertThat(a.sharesStyleWith(b)).isTrue()
    }

    @Test
    fun `겹치는 스타일이 없으면 공유하지 않는다`() {
        val a = ProductAttributes(styles = setOf("Modern"))
        val b = ProductAttributes(styles = setOf("Farmhouse"))

        assertThat(a.sharesStyleWith(b)).isFalse()
    }

    @Test
    fun `한쪽이라도 브랜드가 없으면 같은 브랜드가 아니다`() {
        val noBrand = ProductAttributes(brand = null)
        val lenox = ProductAttributes(brand = "Lenox")

        assertThat(noBrand.isSameBrandAs(lenox)).isFalse()
        assertThat(noBrand.isSameBrandAs(noBrand)).isFalse()
        assertThat(lenox.isSameBrandAs(ProductAttributes(brand = "Lenox"))).isTrue()
    }

    @Test
    fun `가격대 거리는 단계 차이다`() {
        assertThat(PriceTier.PREMIUM.distanceTo(PriceTier.PREMIUM)).isEqualTo(0)
        assertThat(PriceTier.PREMIUM.distanceTo(PriceTier.LUXURY)).isEqualTo(1)
        assertThat(PriceTier.LUXURY.distanceTo(PriceTier.BUDGET)).isEqualTo(3)
    }

    @Test
    fun `한쪽이라도 가격대가 없으면 거리를 알 수 없다`() {
        val a = ProductAttributes(priceTier = PriceTier.PREMIUM)
        val b = ProductAttributes()

        assertThat(a.priceDistanceTo(b)).isNull()
    }
}
