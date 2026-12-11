package com.swacademy.interior.shopping.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class CartTest {

    private val cart = Cart.of("member-1")

    @Test
    fun `같은 상품을 다시 담으면 줄을 늘리지 않고 수량만 늘린다`() {
        assertThat(cart.add("A", 1)).isTrue()
        assertThat(cart.add("A", 2)).isFalse()
        cart.add("B")

        assertThat(cart.lines().map { it.itemId to it.quantity }).containsExactly("A" to 3, "B" to 1)
        assertThat(cart.totalQuantity()).isEqualTo(4)
    }

    @Test
    fun `수량은 최대 개수를 넘지 않는다`() {
        cart.add("A", 90)
        cart.add("A", 20)

        assertThat(cart.lines().single().quantity).isEqualTo(Cart.MAX_QUANTITY)
    }

    @Test
    fun `수량을 바꾸고, 범위를 벗어나거나 없는 상품이면 거절한다`() {
        cart.add("A")
        cart.changeQuantity("A", 5)

        assertThat(cart.lines().single().quantity).isEqualTo(5)
        assertThatThrownBy { cart.changeQuantity("A", 0) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { cart.changeQuantity("A", 100) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { cart.changeQuantity("Z", 1) }.isInstanceOf(CartException.ItemNotInCart::class.java)
    }

    @Test
    fun `빼면 사라지고 두 번째는 아무것도 바꾸지 않는다`() {
        cart.add("A")

        assertThat(cart.remove("A")).isTrue()
        assertThat(cart.remove("A")).isFalse()
        assertThat(cart.lines()).isEmpty()
    }
}
