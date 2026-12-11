package com.swacademy.interior.shopping.domain

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OrderColumn
import jakarta.persistence.Table
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * 주문. 장바구니에서 고른 상품을 그때 가격으로 묶는다 (상품 이름·가격은 주문 시점 값을 남긴다: 나중에 카탈로그가 바뀌어도 그대로).
 * 결제는 아직 없어서 주문하면 바로 PLACED(주문 완료). 토스 결제를 붙이면 그 앞에 결제 단계가 생긴다.
 * 주문 완료 → 상품 준비중 → 배송중 → 배송 완료. 배송 전(주문 완료·상품 준비중)까지만 취소할 수 있다.
 * 배송 완료된 주문의 상품에만 리뷰를 쓸 수 있다 (실제 쇼핑몰처럼)
 */
/* JPQL 에서 ORDER 는 예약어라 엔티티 이름을 바꾼다 */
@Entity(name = "ShopOrder")
@Table(name = "shop_order")
class Order private constructor(
    @Id
    @Column(name = "order_id")
    val id: String,

    @Column(name = "member_id", nullable = false)
    val memberId: String,

    @Column(name = "placed_at", nullable = false)
    val placedAt: Instant,
) {
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: OrderStatus = OrderStatus.PLACED
        protected set

    @Column(name = "shipped_at")
    var shippedAt: Instant? = null
        protected set

    @Column(name = "delivered_at")
    var deliveredAt: Instant? = null
        protected set

    @Column(name = "cancelled_at")
    var cancelledAt: Instant? = null
        protected set

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "shop_order_line", joinColumns = [JoinColumn(name = "order_id")])
    @OrderColumn(name = "line_order")
    protected var lines: MutableList<OrderLine> = mutableListOf()

    fun lines(): List<OrderLine> = lines.toList()

    /** 가격을 모르는 상품은 0원으로 잡혀 있다 (시연 카탈로그에 가격 없는 상품이 있다) */
    fun totalKrw(): Long = lines.sumOf { it.unitPriceKrw.toLong() * it.quantity }

    fun contains(itemId: String): Boolean = lines.any { it.itemId == itemId }

    fun isCancelled(): Boolean = status == OrderStatus.CANCELLED

    fun isDelivered(): Boolean = status == OrderStatus.DELIVERED

    /** 배송이 시작되기 전(주문 완료·상품 준비중)까지만 */
    fun isCancellable(): Boolean = status == OrderStatus.PLACED || status == OrderStatus.PREPARING

    /** 아직 배송 완료·취소가 아닌 주문 (배송 진행을 따라갈 대상) */
    fun isInProgress(): Boolean = !isDelivered() && !isCancelled()

    fun cancel(at: Instant = Instant.now()) {
        if (!isCancellable()) throw OrderException.NotCancellable(id)
        status = OrderStatus.CANCELLED
        cancelledAt = at
    }

    fun startPreparing() {
        check(status == OrderStatus.PLACED) { "주문 완료 상태에서만 상품 준비를 시작할 수 있습니다" }
        status = OrderStatus.PREPARING
    }

    fun ship(at: Instant = Instant.now()) {
        check(status == OrderStatus.PREPARING) { "상품 준비중일 때만 배송을 시작할 수 있습니다" }
        status = OrderStatus.SHIPPING
        shippedAt = at
    }

    fun deliver(at: Instant = Instant.now()) {
        check(status == OrderStatus.SHIPPING) { "배송중일 때만 배송 완료할 수 있습니다" }
        status = OrderStatus.DELIVERED
        deliveredAt = at
    }

    /**
     * 시연용 배송: 주문 시각에서 지난 시간만큼 단계를 넘긴다 (실제 택배 연동이 없어서).
     * 단계를 건너뛰지 않고 차례로 넘기며, 각 단계 시각은 일정표의 시각으로 남긴다. 바뀌었으면 true
     */
    fun followSchedule(schedule: FulfillmentSchedule, now: Instant): Boolean {
        if (!isInProgress()) return false
        val before = status
        val target = schedule.statusAt(placedAt, now)
        if (status == OrderStatus.PLACED && target.ordinal >= OrderStatus.PREPARING.ordinal) startPreparing()
        if (status == OrderStatus.PREPARING && target.ordinal >= OrderStatus.SHIPPING.ordinal) ship(placedAt.plus(schedule.shipAfter))
        if (status == OrderStatus.SHIPPING && target == OrderStatus.DELIVERED) deliver(placedAt.plus(schedule.deliverAfter))
        return status != before
    }

    override fun equals(other: Any?): Boolean = other is Order && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val MAX_LINES = 100

        fun place(memberId: String, lines: List<OrderLine>, at: Instant = Instant.now()): Order {
            require(memberId.isNotBlank()) { "회원 번호가 비어 있습니다" }
            if (lines.isEmpty()) throw OrderException.EmptyOrder()
            require(lines.size <= MAX_LINES) { "한 번에 ${MAX_LINES}개 상품까지 주문할 수 있습니다" }
            require(lines.map { it.itemId }.toSet().size == lines.size) { "같은 상품이 두 줄로 들어 있습니다" }
            return Order(UUID.randomUUID().toString(), memberId, at).apply { this.lines += lines }
        }
    }
}

/** 진행 순서대로 (ordinal 로 비교한다). 취소는 맨 뒤 */
enum class OrderStatus { PLACED, PREPARING, SHIPPING, DELIVERED, CANCELLED }

/** 시연용 배송 일정: 주문 뒤 언제 상품 준비 · 배송 시작 · 배송 완료가 되는지 */
data class FulfillmentSchedule(
    val prepareAfter: Duration,
    val shipAfter: Duration,
    val deliverAfter: Duration,
) {
    init {
        require(!prepareAfter.isNegative && prepareAfter <= shipAfter && shipAfter <= deliverAfter) {
            "배송 일정은 상품 준비 ≤ 배송 시작 ≤ 배송 완료 순이어야 합니다"
        }
    }

    fun statusAt(placedAt: Instant, now: Instant): OrderStatus {
        val elapsed = Duration.between(placedAt, now)
        return when {
            elapsed >= deliverAfter -> OrderStatus.DELIVERED
            elapsed >= shipAfter -> OrderStatus.SHIPPING
            elapsed >= prepareAfter -> OrderStatus.PREPARING
            else -> OrderStatus.PLACED
        }
    }
}

/** 주문의 상품 한 줄 (주문 시점의 이름·가격) */
@Embeddable
class OrderLine(
    @Column(name = "item_id", nullable = false)
    val itemId: String,

    @Column(name = "name", nullable = false)
    val name: String,

    @Column(name = "unit_price_krw", nullable = false)
    val unitPriceKrw: Int,

    @Column(name = "quantity", nullable = false)
    val quantity: Int,
) {
    init {
        require(itemId.isNotBlank()) { "상품 번호가 비어 있습니다" }
        require(unitPriceKrw >= 0) { "가격은 0원 이상이어야 합니다" }
        require(quantity in 1..Cart.MAX_QUANTITY) { "수량은 1~${Cart.MAX_QUANTITY}개여야 합니다" }
    }
}

sealed class OrderException(message: String) : RuntimeException(message) {
    class EmptyOrder : OrderException("주문할 상품이 없습니다")
    class OrderNotFound(orderId: String) : OrderException("주문을 찾을 수 없습니다: $orderId")
    class NotCancellable(orderId: String) : OrderException("배송이 시작된 주문은 취소할 수 없어요: $orderId")
}
