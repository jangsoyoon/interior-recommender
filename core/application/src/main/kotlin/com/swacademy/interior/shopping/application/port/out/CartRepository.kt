package com.swacademy.interior.shopping.application.port.out

import com.swacademy.interior.shopping.domain.Cart
import org.springframework.data.repository.Repository

/** 장바구니 저장소. Spring Data JPA가 직접 구현한다 */
interface CartRepository : Repository<Cart, String> {
    fun save(cart: Cart): Cart

    fun findById(memberId: String): Cart?
}
