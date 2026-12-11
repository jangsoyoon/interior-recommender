package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class ProductSpecTest {

    @Test
    fun `아는 값만으로 한 줄 요약과 수납 칸 수를 만든다`() {
        val spec = ProductSpec(ProductId("N1"), widthCm = 45, depthCm = 40, heightCm = 60, drawers = 1, shelves = 1, storage = 2, tone = 4)

        assertThat(spec.compartments()).isEqualTo(2)
        assertThat(spec.footprint()).isEqualTo(1800)
        assertThat(spec.summary()).isEqualTo("가로45×깊이40×높이60cm · 서랍 1 · 선반 1 · 수납 2/5 · 밝기 4/5(1=밝음)")
    }

    @Test
    fun `모르는 값은 비워 두고, 범위를 벗어난 값은 거절한다`() {
        val unknown = ProductSpec(ProductId("N2"))

        assertThat(unknown.compartments()).isNull()
        assertThat(unknown.summary()).isEmpty()
        assertThatThrownBy { ProductSpec(ProductId("N3"), storage = 7) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
