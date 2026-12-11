package com.swacademy.interior.shopping.application.service

import com.swacademy.interior.shopping.application.port.`in`.OrderFulfillmentUseCase
import com.swacademy.interior.shopping.application.port.out.OrderRepository
import com.swacademy.interior.shopping.domain.FulfillmentSchedule
import com.swacademy.interior.shopping.domain.OrderStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/** 시연용 배송 진행. 일정(FulfillmentSchedule)은 실행 모듈 설정(interior.demo-fulfillment)에서 온다 */
@Service
@Transactional
class OrderFulfillmentService(
    private val orders: OrderRepository,
    private val schedule: FulfillmentSchedule,
) : OrderFulfillmentUseCase {

    override fun advanceDue(now: Instant): Int =
        orders.findByStatusIn(IN_PROGRESS).count { it.followSchedule(schedule, now) }

    companion object {
        private val IN_PROGRESS = listOf(OrderStatus.PLACED, OrderStatus.PREPARING, OrderStatus.SHIPPING)
    }
}
