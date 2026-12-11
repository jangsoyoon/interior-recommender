package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class PriceTest {

    @Test
    fun `수량을 곱하면 합계가 원 단위로 나온다 (큰 금액도 넘치지 않게)`() {
        assertThat(Price(252_000) * 3).isEqualTo(756_000L)
        assertThat(Price(Int.MAX_VALUE) * 99).isEqualTo(Int.MAX_VALUE.toLong() * 99)
    }

    @Test
    fun `가격은 0보다 커야 한다`() {
        assertThatThrownBy { Price(0) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `원본 가격이 없으면 예상가로 표시한다`() {
        assertThat(Price(45_800, estimated = true).estimated).isTrue()
        assertThat(Price(45_800).estimated).isFalse()
    }
}
