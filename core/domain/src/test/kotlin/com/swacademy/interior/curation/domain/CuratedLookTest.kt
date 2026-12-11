package com.swacademy.interior.curation.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class CuratedLookTest {

    private fun items(n: Int) = (1..n).map { CuratedItem("I$it", "설명 $it") }

    @Test
    fun `같은 상품은 한 번만 넣고, 상품은 3~8개여야 한다`() {
        val look = CuratedLook.publish("원목 침실", " 따뜻한 원목 침실 ", "원목으로 채운 방이에요.", items(3) + CuratedItem("I1", "중복"))

        assertThat(look.title).isEqualTo("따뜻한 원목 침실")
        assertThat(look.items().map { it.itemId }).containsExactly("I1", "I2", "I3")
        assertThatThrownBy { CuratedLook.publish("t", "t", "s", items(2)) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { CuratedLook.publish("t", "t", "s", items(9)) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `한 줄 설명은 길면 자른다`() {
        assertThat(CuratedItem("I1", "가".repeat(200)).note).hasSize(CuratedItem.NOTE_MAX)
    }
}
