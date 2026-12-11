package com.swacademy.interior.shopping.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

class OrderAndReviewTest {

    @Test
    fun `주문은 그때 이름·가격을 남기고 합계를 낸다, 취소는 한 번만`() {
        val order = Order.place("m1", listOf(OrderLine("T1", "식탁", 300_000, 2), OrderLine("C1", "의자", 50_000, 1)))

        assertThat(order.totalKrw()).isEqualTo(650_000)
        assertThat(order.contains("T1")).isTrue()
        order.cancel()
        assertThat(order.isCancelled()).isTrue()
        assertThatThrownBy { order.cancel() }.isInstanceOf(OrderException.NotCancellable::class.java)
    }

    @Test
    fun `시연 배송은 지난 시간만큼 단계를 차례로 넘기고, 배송이 시작되면 취소할 수 없다`() {
        val placed = Instant.parse("2026-12-11T00:00:00Z")
        val schedule = FulfillmentSchedule(Duration.ofSeconds(30), Duration.ofMinutes(2), Duration.ofMinutes(5))
        val order = Order.place("m1", listOf(OrderLine("T1", "식탁", 300_000, 1)), placed)

        assertThat(order.followSchedule(schedule, placed.plusSeconds(10))).isFalse()
        assertThat(order.status).isEqualTo(OrderStatus.PLACED)

        order.followSchedule(schedule, placed.plusSeconds(150))
        assertThat(order.status).isEqualTo(OrderStatus.SHIPPING)
        assertThat(order.shippedAt).isEqualTo(placed.plusSeconds(120))
        assertThatThrownBy { order.cancel() }.isInstanceOf(OrderException.NotCancellable::class.java)

        order.followSchedule(schedule, placed.plusSeconds(3600))
        assertThat(order.isDelivered()).isTrue()
        assertThat(order.deliveredAt).isEqualTo(placed.plusSeconds(300))
        assertThat(order.followSchedule(schedule, placed.plusSeconds(7200))).isFalse()
    }

    @Test
    fun `취소한 주문은 배송이 진행되지 않는다`() {
        val placed = Instant.parse("2026-12-11T00:00:00Z")
        val order = Order.place("m1", listOf(OrderLine("T1", "식탁", 300_000, 1)), placed)
        order.cancel(placed.plusSeconds(5))

        assertThat(order.followSchedule(FulfillmentSchedule(Duration.ZERO, Duration.ZERO, Duration.ZERO), placed.plusSeconds(60))).isFalse()
        assertThat(order.status).isEqualTo(OrderStatus.CANCELLED)
    }

    @Test
    fun `빈 주문이나 같은 상품 두 줄은 만들 수 없다`() {
        assertThatThrownBy { Order.place("m1", emptyList()) }.isInstanceOf(OrderException.EmptyOrder::class.java)
        assertThatThrownBy { Order.place("m1", listOf(OrderLine("T1", "a", 1, 1), OrderLine("T1", "a", 1, 1))) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `리뷰는 별점 1~5, 제목 1~60자, 내용 10자 이상이고 고치면 갱신 시각이 바뀐다`() {
        val review = MemberReview.write("m1", "T1", 5, "  좋아요 ", "튼튼하고 예뻐요 추천합니다")

        assertThat(review.title).isEqualTo("좋아요")
        review.edit(4, "괜찮아요", "조금 흔들리지만 쓸 만해요")
        assertThat(review.rating).isEqualTo(4)
        assertThat(review.updatedAt).isAfterOrEqualTo(review.createdAt)
        assertThatThrownBy { MemberReview.write("m1", "T1", 6, "a", "열 글자는 넘는 내용입니다") }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { MemberReview.write("m1", "T1", 3, "a", "짧아요") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
