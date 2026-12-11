package com.swacademy.interior.shopping.application.service

import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.AddToCartCommand
import com.swacademy.interior.shopping.application.port.`in`.CartEntry
import com.swacademy.interior.shopping.application.port.`in`.CartUseCase
import com.swacademy.interior.shopping.application.port.`in`.CartView
import com.swacademy.interior.shopping.application.port.out.CartRepository
import com.swacademy.interior.shopping.domain.Cart
import com.swacademy.interior.shopping.domain.CartException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CartService(
    private val carts: CartRepository,
    private val products: ProductRepository,
) : CartUseCase {

    @Transactional(readOnly = true)
    override fun cart(memberId: String): CartView = view(carts.findById(memberId))

    override fun add(command: AddToCartCommand): CartView {
        products.findById(ProductId(command.itemId)) ?: throw CartException.ProductNotFound(command.itemId)
        val cart = carts.findById(command.memberId) ?: carts.save(Cart.of(command.memberId))
        cart.add(command.itemId, command.quantity)
        return view(cart)
    }

    override fun changeQuantity(memberId: String, itemId: String, quantity: Int): CartView {
        val cart = carts.findById(memberId) ?: throw CartException.ItemNotInCart(itemId)
        cart.changeQuantity(itemId, quantity)
        return view(cart)
    }

    override fun remove(memberId: String, itemId: String): CartView {
        val cart = carts.findById(memberId) ?: return CartView(emptyList())
        cart.remove(itemId)
        return view(cart)
    }

    private fun view(cart: Cart?): CartView {
        val lines = cart?.lines().orEmpty()
        val byId = products.findAllByIds(lines.map { ProductId(it.itemId) }).associateBy { it.id.value }
        return CartView(lines.mapNotNull { line -> byId[line.itemId]?.let { CartEntry(it, line.quantity, line.addedAt) } })
    }
}
