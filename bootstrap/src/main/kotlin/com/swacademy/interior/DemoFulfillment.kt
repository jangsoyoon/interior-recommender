package com.swacademy.interior

import com.swacademy.interior.shopping.application.port.`in`.OrderFulfillmentUseCase
import com.swacademy.interior.shopping.domain.FulfillmentSchedule
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant

/**
 * 시연용 배송 진행 (실제 택배 연동이 없어서). 주문 뒤 정해진 시간이 지나면 상품 준비중 → 배송중 → 배송 완료로 넘긴다.
 * 시연할 때 기다리지 않게 기본값을 짧게 둔다. 실제 택배를 붙이면 enabled=false 로 끄고 배송 조회로 바꾼다
 */
@ConfigurationProperties(prefix = "interior.demo-fulfillment")
data class DemoFulfillmentProperties(
    val enabled: Boolean = true,
    val prepareAfter: Duration = Duration.ofSeconds(30),
    val shipAfter: Duration = Duration.ofMinutes(2),
    val deliverAfter: Duration = Duration.ofMinutes(5),
)

@Configuration
@EnableScheduling
@EnableConfigurationProperties(DemoFulfillmentProperties::class)
class DemoFulfillmentConfig {
    @Bean
    fun fulfillmentSchedule(properties: DemoFulfillmentProperties) =
        FulfillmentSchedule(properties.prepareAfter, properties.shipAfter, properties.deliverAfter)
}

@Component
@ConditionalOnProperty(prefix = "interior.demo-fulfillment", name = ["enabled"], havingValue = "true", matchIfMissing = true)
class DemoFulfillmentScheduler(
    private val fulfillment: OrderFulfillmentUseCase,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** 15초마다: 단계가 넘어갈 주문만 바꾼다 */
    @Scheduled(fixedDelayString = "PT15S", initialDelayString = "PT10S")
    fun advance() {
        val changed = fulfillment.advanceDue(Instant.now())
        if (changed > 0) log.info("시연 배송 진행: 주문 {}건 단계 변경", changed)
    }
}
