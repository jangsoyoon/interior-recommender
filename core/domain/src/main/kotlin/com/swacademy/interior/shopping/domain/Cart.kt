package com.swacademy.interior.shopping.domain

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OrderColumn
import jakarta.persistence.Table
import java.time.Instant

/**
 * 장바구니. 회원마다 하나 (회원 번호가 곧 장바구니 번호). 도메인 엔티티와 JPA 엔티티를 통합한다.
 * 같은 상품은 한 줄로 모으고 수량만 늘린다. 상태는 도메인 메서드로만 바뀐다: add / changeQuantity / remove
 */
@Entity
@Table(name = "cart")
class Cart private constructor(
    @Id
    @Column(name = "member_id")
    val memberId: String,
) {
    /** 담은 순서대로 */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "cart_line", joinColumns = [JoinColumn(name = "member_id")])
    @OrderColumn(name = "line_order")
    protected var lines: MutableList<CartLine> = mutableListOf()

    fun lines(): List<CartLine> = lines.toList()

    fun contains(itemId: String): Boolean = lines.any { it.itemId == itemId }

    /**
     * 담는다. 이미 있는 상품이면 수량만 늘린다 (최대 MAX_QUANTITY 까지).
     * @return 새 줄을 만들었으면 true, 수량만 늘렸으면 false
     */
    fun add(itemId: String, quantity: Int = 1, at: Instant = Instant.now()): Boolean {
        require(itemId.isNotBlank()) { "상품 번호가 비어 있습니다" }
        requireQuantity(quantity)
        lines.firstOrNull { it.itemId == itemId }?.let {
            it.increase(quantity)
            return false
        }
        require(lines.size < MAX_LINES) { "장바구니에는 ${MAX_LINES}개 상품까지 담을 수 있습니다" }
        lines += CartLine(itemId, quantity, at)
        return true
    }

    /** 수량을 정확히 바꾼다. 장바구니에 없는 상품이면 CartException.ItemNotInCart */
    fun changeQuantity(itemId: String, quantity: Int) {
        requireQuantity(quantity)
        val line = lines.firstOrNull { it.itemId == itemId } ?: throw CartException.ItemNotInCart(itemId)
        line.setTo(quantity)
    }

    /** @return 실제로 뺐으면 true */
    fun remove(itemId: String): Boolean = lines.removeIf { it.itemId == itemId }

    fun totalQuantity(): Int = lines.sumOf { it.quantity }

    override fun equals(other: Any?): Boolean = other is Cart && other.memberId == memberId
    override fun hashCode(): Int = memberId.hashCode()

    companion object {
        const val MAX_LINES = 100
        const val MAX_QUANTITY = 99

        fun of(memberId: String): Cart {
            require(memberId.isNotBlank()) { "회원 번호가 비어 있습니다" }
            return Cart(memberId)
        }

        private fun requireQuantity(quantity: Int) =
            require(quantity in 1..MAX_QUANTITY) { "수량은 1~${MAX_QUANTITY}개여야 합니다" }
    }
}

/** 장바구니의 상품 한 줄 */
@Embeddable
class CartLine(
    @Column(name = "item_id", nullable = false)
    val itemId: String,

    quantity: Int,

    @Column(name = "added_at", nullable = false)
    val addedAt: Instant,
) {
    @Column(name = "quantity", nullable = false)
    var quantity: Int = quantity
        protected set

    internal fun increase(amount: Int) {
        quantity = minOf(quantity + amount, Cart.MAX_QUANTITY)
    }

    internal fun setTo(amount: Int) {
        quantity = amount
    }

    override fun equals(other: Any?): Boolean = other is CartLine && other.itemId == itemId
    override fun hashCode(): Int = itemId.hashCode()
}

sealed class CartException(message: String) : RuntimeException(message) {
    class ItemNotInCart(val itemId: String) : CartException("장바구니에 없는 상품입니다: $itemId")
    class ProductNotFound(val itemId: String) : CartException("상품을 찾을 수 없습니다: $itemId")
}
