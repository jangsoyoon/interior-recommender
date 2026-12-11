package com.swacademy.interior.shopping.application.port.out

/**
 * 결제 대행사(토스페이먼츠) 서버 API. 시크릿 키가 필요해서 서버에서만 부른다.
 * 거절되면 OrderException.PaymentRejected, 키가 없으면 OrderException.PaymentUnavailable
 */
interface PaymentGatewayPort {
    /** 구매자가 결제창에서 인증을 마친 결제를 최종 승인한다 (이때 실제로 돈이 나간다) */
    fun confirm(paymentKey: String, orderId: String, amountKrw: Long)

    /** 승인된 결제를 전액 취소한다 */
    fun cancel(paymentKey: String, reason: String)
}
