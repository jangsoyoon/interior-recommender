package com.swacademy.interior.shopping.application.service

import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.OrderUseCase
import com.swacademy.interior.shopping.application.port.`in`.OrderView
import com.swacademy.interior.shopping.application.port.`in`.PlaceOrderCommand
import com.swacademy.interior.shopping.application.port.out.CartRepository
import com.swacademy.interior.shopping.application.port.out.OrderRepository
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
) : OrderUseCase {

    /** 주문 시점의 상품 이름·가격을 남기고, 주문한 줄은 장바구니에서 뺀다. 카탈로그에서 빠진 상품은 주문하지 않는다 */
    override fun place(command: PlaceOrderCommand): OrderView {
        val cart = carts.findById(command.memberId) ?: throw OrderException.EmptyOrder()
        val picked = cart.lines().filter { command.itemIds.isEmpty() || it.itemId in command.itemIds }
        val byId = products.findAllByIds(picked.map { ProductId(it.itemId) }).associateBy { it.id.value }
        val lines = picked.mapNotNull { line ->
            byId[line.itemId]?.let { OrderLine(line.itemId, it.name, it.price?.krw ?: 0, line.quantity) }
        }
        val order = orders.save(Order.place(command.memberId, lines))
        lines.forEach { cart.remove(it.itemId) }
        return OrderView(order, lines.mapNotNull { l -> byId[l.itemId]?.let { l.itemId to it } }.toMap())
    }

    override fun cancel(memberId: String, orderId: String): OrderView {
        val order = orders.findById(orderId)?.takeIf { it.memberId == memberId } ?: throw OrderException.OrderNotFound(orderId)
        order.cancel()
        val byId = products.findAllByIds(order.lines().map { ProductId(it.itemId) }).associateBy { it.id.value }
        return OrderView(order, order.lines().mapNotNull { l -> byId[l.itemId]?.let { l.itemId to it } }.toMap())
    }

    @Transactional(readOnly = true)
    override fun orders(memberId: String): List<OrderView> {
        val list = orders.findByMemberIdOrderByPlacedAtDesc(memberId)
        val ids = list.flatMap { o -> o.lines().map { ProductId(it.itemId) } }.toSet()
        val byId = products.findAllByIds(ids).associateBy { it.id.value }
        return list.map { o -> OrderView(o, o.lines().mapNotNull { l -> byId[l.itemId]?.let { l.itemId to it } }.toMap()) }
    }
}
