package com.swacademy.interior.shopping.application.service

import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.ConfirmPaymentCommand
import com.swacademy.interior.shopping.application.port.`in`.OrderUseCase
import com.swacademy.interior.shopping.application.port.`in`.OrderView
import com.swacademy.interior.shopping.application.port.`in`.PlaceOrderCommand
import com.swacademy.interior.shopping.application.port.out.CartRepository
import com.swacademy.interior.shopping.application.port.out.OrderRepository
import com.swacademy.interior.shopping.application.port.out.PaymentGatewayPort
import com.swacademy.interior.shopping.domain.Order
import com.swacademy.interior.shopping.domain.OrderException
import com.swacademy.interior.shopping.domain.OrderLine
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class OrderService(
    private val orders: OrderRepository,
    private val carts: CartRepository,
    private val products: ProductRepository,
    private val payments: PaymentGatewayPort,
) : OrderUseCase {

    /** 주문 시점의 상품 이름·가격을 남기고, 주문한 줄은 장바구니에서 뺀다. 카탈로그에서 빠진 상품은 주문하지 않는다 */
    override fun place(command: PlaceOrderCommand): OrderView {
        val (lines, byId) = pick(command)
        val order = orders.save(Order.place(command.memberId, lines))
        removeFromCart(order)
        return OrderView(order, byId.filterKeys { order.contains(it) })
    }

    override fun checkout(command: PlaceOrderCommand): OrderView {
        val (lines, byId) = pick(command)
        val order = orders.save(Order.checkout(command.memberId, lines))
        return OrderView(order, byId.filterKeys { order.contains(it) })
    }

    /**
     * 금액 확인 → 토스 승인 → 주문 완료 순. 금액이 다르면 토스를 부르지 않는다 (결제창 주소의 amount 는 구매자가 바꿀 수 있다).
     * 토스 승인 뒤 DB 저장이 실패하면 돈만 나간 상태가 될 수 있어, 그때는 운영자가 토스 결제 내역으로 맞춘다 (시연 범위)
     */
    override fun confirmPayment(command: ConfirmPaymentCommand): OrderView {
        val order = mine(command.memberId, command.orderId)
        if (!order.isAwaitingPayment()) {
            if (order.paymentKey == command.paymentKey) return view(order) // 성공 화면 새로고침
            throw OrderException.NotAwaitingPayment(order.id)
        }
        if (command.amountKrw != order.totalKrw()) throw OrderException.AmountMismatch()
        payments.confirm(command.paymentKey, order.id, order.totalKrw())
        order.markPaid(command.paymentKey)
        removeFromCart(order)
        return view(order)
    }

    override fun cancel(memberId: String, orderId: String): OrderView {
        val order = mine(memberId, orderId)
        order.cancel()
        // 토스 취소가 실패하면 예외로 트랜잭션이 되돌아가 주문도 취소되지 않는다
        order.paymentKey?.let { payments.cancel(it, "구매자 주문 취소") }
        return view(order)
    }

    /** 결제 대기 주문(결제창을 닫은 것)은 보이지 않는다 */
    @Transactional(readOnly = true)
    override fun orders(memberId: String): List<OrderView> {
        val list = orders.findByMemberIdOrderByPlacedAtDesc(memberId).filterNot { it.isAwaitingPayment() }
        val ids = list.flatMap { o -> o.lines().map { ProductId(it.itemId) } }.toSet()
        val byId = products.findAllByIds(ids).associateBy { it.id.value }
        return list.map { o -> OrderView(o, o.lines().mapNotNull { l -> byId[l.itemId]?.let { l.itemId to it } }.toMap()) }
    }

    private fun pick(command: PlaceOrderCommand): Pair<List<OrderLine>, Map<String, Product>> {
        val cart = carts.findById(command.memberId) ?: throw OrderException.EmptyOrder()
        val picked = cart.lines().filter { command.itemIds.isEmpty() || it.itemId in command.itemIds }
        val byId = products.findAllByIds(picked.map { ProductId(it.itemId) }).associateBy { it.id.value }
        val lines = picked.mapNotNull { line ->
            byId[line.itemId]?.let { OrderLine(line.itemId, it.name, it.price?.krw ?: 0, line.quantity) }
        }
        return lines to byId
    }

    private fun removeFromCart(order: Order) {
        val cart = carts.findById(order.memberId) ?: return
        order.lines().forEach { cart.remove(it.itemId) }
    }

    private fun mine(memberId: String, orderId: String): Order =
        orders.findById(orderId)?.takeIf { it.memberId == memberId } ?: throw OrderException.OrderNotFound(orderId)

    private fun view(order: Order): OrderView {
        val byId = products.findAllByIds(order.lines().map { ProductId(it.itemId) }).associateBy { it.id.value }
        return OrderView(order, order.lines().mapNotNull { l -> byId[l.itemId]?.let { l.itemId to it } }.toMap())
    }
}
