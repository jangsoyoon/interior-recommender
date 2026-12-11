package com.swacademy.interior.shopping.adapter.out.payment

import com.swacademy.interior.shopping.application.port.out.PaymentGatewayPort
import com.swacademy.interior.shopping.domain.OrderException
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import tools.jackson.databind.json.JsonMapper
import java.time.Duration
import java.util.Base64

@ConfigurationProperties(prefix = "interior.toss")
data class TossPaymentsProperties(
    /** 주문서형·결제창형 연동 시크릿 키 (test_gsk_… / live_gsk_…). 서버 전용 비밀 값: 환경 변수로만 */
    val secretKey: String = "",
    val apiBase: String = "https://api.tosspayments.com",
)

@Configuration
@EnableConfigurationProperties(TossPaymentsProperties::class)
class TossPaymentsConfig

/**
 * 토스페이먼츠 결제 승인(POST /v1/payments/confirm)·취소(POST /v1/payments/{paymentKey}/cancel).
 * 인증은 Basic: base64("시크릿키:"). 실패하면 토스가 준 code·message 를 OrderException.PaymentRejected 로 넘긴다
 */
@Component
class TossPaymentsAdapter(
    private val properties: TossPaymentsProperties,
) : PaymentGatewayPort {
    private val log = LoggerFactory.getLogger(javaClass)
    private val json = JsonMapper.builder().build()

    // 승인은 카드사 응답을 기다리므로 넉넉히 (토스 권장: 읽기 시간 제한을 짧게 두지 않기)
    private val http = RestClient.builder()
        .baseUrl(properties.apiBase)
        .requestFactory(SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(Duration.ofSeconds(5))
            setReadTimeout(Duration.ofSeconds(60))
        })
        .build()

    init {
        when {
            properties.secretKey.isBlank() -> log.warn("토스페이먼츠 시크릿 키가 없어 결제 승인을 할 수 없습니다 (TOSS_SECRET_KEY)")
            properties.secretKey.startsWith("live_") -> log.warn("토스페이먼츠 라이브 키로 켜졌습니다: 실제 결제가 일어납니다")
        }
    }

    override fun confirm(paymentKey: String, orderId: String, amountKrw: Long) {
        post("/v1/payments/confirm", mapOf("paymentKey" to paymentKey, "orderId" to orderId, "amount" to amountKrw))
        log.info("결제 승인: 주문 {} {}원", orderId, amountKrw)
    }

    override fun cancel(paymentKey: String, reason: String) {
        post("/v1/payments/${paymentKey}/cancel", mapOf("cancelReason" to reason), idempotencyKey = "cancel-$paymentKey")
        log.info("결제 취소 완료")
    }

    private fun post(path: String, body: Map<String, Any>, idempotencyKey: String? = null) {
        if (properties.secretKey.isBlank()) throw OrderException.PaymentUnavailable()
        try {
            http.post().uri(path)
                .header(HttpHeaders.AUTHORIZATION, authorization(properties.secretKey))
                .apply { if (idempotencyKey != null) header("Idempotency-Key", idempotencyKey) }
                .contentType(MediaType.APPLICATION_JSON)
                .body(json.writeValueAsString(body))
                .retrieve()
                .toBodilessEntity()
        } catch (e: RestClientResponseException) {
            val error = runCatching { json.readTree(e.responseBodyAsString) }.getOrNull()
            val code = error?.path("code")?.asString()?.takeIf { it.isNotBlank() } ?: "HTTP_${e.statusCode.value()}"
            val message = error?.path("message")?.asString()?.takeIf { it.isNotBlank() } ?: "결제를 처리하지 못했어요"
            log.warn("토스페이먼츠 거절: {} {}", code, message)
            throw OrderException.PaymentRejected(code, message)
        } catch (e: RestClientException) {
            log.warn("토스페이먼츠 연결 실패: {}", e.message)
            throw OrderException.PaymentRejected("NETWORK_ERROR", "결제 서버에 연결하지 못했어요. 잠시 후 다시 시도해 주세요")
        }
    }

    companion object {
        /** 시크릿 키 뒤에 콜론을 붙여 base64 (비밀번호 없는 Basic 인증) */
        fun authorization(secretKey: String): String =
            "Basic " + Base64.getEncoder().encodeToString("$secretKey:".toByteArray(Charsets.UTF_8))
    }
}
