package com.swacademy.interior.shopping.adapter.out.payment

import com.swacademy.interior.shopping.domain.OrderException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class TossPaymentsAdapterTest {

    @Test
    fun `시크릿 키 뒤에 콜론을 붙여 Basic 인증 헤더를 만든다`() {
        // 토스 문서 예: test_sk_... + ":" 를 base64
        assertThat(TossPaymentsAdapter.authorization("abc")).isEqualTo("Basic YWJjOg==")
    }

    @Test
    fun `시크릿 키가 없으면 토스를 부르지 않고 결제 준비 안 됨으로 거절한다`() {
        val adapter = TossPaymentsAdapter(TossPaymentsProperties(secretKey = ""))
        assertThatThrownBy { adapter.confirm("pk", "order-1", 1000) }
            .isInstanceOf(OrderException.PaymentUnavailable::class.java)
    }
}
