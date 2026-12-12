package com.swacademy.interior.shopping

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.shopping.application.port.`in`.ConfirmPaymentCommand
import com.swacademy.interior.shopping.application.port.`in`.OrderFulfillmentUseCase
import com.swacademy.interior.shopping.application.port.`in`.OrderUseCase
import com.swacademy.interior.shopping.application.port.`in`.PlaceOrderCommand
import com.swacademy.interior.shopping.application.port.`in`.ReviewWritingUseCase
import com.swacademy.interior.shopping.application.port.`in`.WriteReviewCommand
import com.swacademy.interior.shopping.application.port.out.CartRepository
import com.swacademy.interior.shopping.application.port.out.DemoReviewHidingPort
import com.swacademy.interior.shopping.application.port.out.MemberReviewRepository
import com.swacademy.interior.shopping.application.port.out.OrderRepository
import com.swacademy.interior.shopping.application.port.out.PaymentGatewayPort
import com.swacademy.interior.shopping.application.service.MemberReviewService
import com.swacademy.interior.shopping.application.service.OrderFulfillmentService
import com.swacademy.interior.shopping.application.service.OrderService
import com.swacademy.interior.shopping.domain.Cart
import com.swacademy.interior.shopping.domain.FulfillmentSchedule
import com.swacademy.interior.shopping.domain.MemberReview
import com.swacademy.interior.shopping.domain.Order
import com.swacademy.interior.shopping.domain.OrderException
import com.swacademy.interior.shopping.domain.OrderStatus
import com.swacademy.interior.shopping.domain.ReviewException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** 주문과 리뷰 쓰기. UseCase 인터페이스 기준으로만 테스트한다. */
class OrderAndReviewUseCaseTest {

    private val products = FakeProductRepository().apply {
        save(product("T1", TABLES, priceKrw = 300_000), product("C1", CHAIRS, priceKrw = 50_000), product("C2", CHAIRS))
    }
    private val carts = Carts()
    private val orders = Orders()
    private val reviews = Reviews()
    private val demo = mutableMapOf<String, Set<String>>()
    private val payments = Payments()
    private val ordering: OrderUseCase = OrderService(orders, carts, products, payments)
    private val hidden = HiddenReviews()
    private val writing: ReviewWritingUseCase =
        MemberReviewService(reviews, orders, { demo[it].orEmpty() }, products, hidden)
    private val schedule = FulfillmentSchedule(Duration.ofSeconds(30), Duration.ofMinutes(2), Duration.ofMinutes(5))
    private val fulfillment: OrderFulfillmentUseCase = OrderFulfillmentService(orders, schedule)



    private fun cartOf(memberId: String, vararg items: Pair<String, Int>) =
        carts.save(Cart.of(memberId).apply { items.forEach { (id, q) -> add(id, q) } })

    @Test
    fun `장바구니에서 고른 상품만 그때 가격으로 주문하고, 주문한 줄은 장바구니에서 빠진다`() {
        cartOf("m", "T1" to 2, "C1" to 1, "C2" to 1)

        val view = ordering.place(PlaceOrderCommand("m", listOf("T1", "C2")))

        assertThat(view.order.lines().map { it.itemId }).containsExactly("T1", "C2")
        assertThat(view.order.totalKrw()).isEqualTo(600_000)   // C2 는 가격이 없어 0원
        assertThat(carts.findById("m")!!.lines().map { it.itemId }).containsExactly("C1")
        assertThat(ordering.orders("m").single().order.id).isEqualTo(view.order.id)
    }

    @Test
    fun `장바구니가 비었거나 고른 상품이 없으면 주문할 수 없다`() {
        assertThatThrownBy { ordering.place(PlaceOrderCommand("nobody")) }.isInstanceOf(OrderException.EmptyOrder::class.java)
        cartOf("m", "T1" to 1)
        assertThatThrownBy { ordering.place(PlaceOrderCommand("m", listOf("C1"))) }.isInstanceOf(OrderException.EmptyOrder::class.java)
    }

    @Test
    fun `배송 완료된 상품에만 리뷰를 쓰고, 다시 쓰면 고친다`() {
        cartOf("m", "T1" to 1)
        ordering.place(PlaceOrderCommand("m"))
        assertThat(writing.eligibility("m", "T1").canWrite()).isFalse()   // 주문만 하고 아직 배송 전
        assertThatThrownBy { writing.write(WriteReviewCommand("m", "T1", 5, "좋아요", "튼튼하고 예뻐요 추천해요")) }
            .isInstanceOf(ReviewException.NotPurchased::class.java)

        fulfillment.advanceDue(Instant.now().plus(Duration.ofHours(1)))
        writing.write(WriteReviewCommand("m", "T1", 5, "좋아요", "튼튼하고 예뻐요 추천해요"))
        writing.write(WriteReviewCommand("m", "T1", 3, "그럭저럭", "조금 흔들려서 아쉬워요"))

        val mine = writing.myReviews("m").single()
        assertThat(mine.review.rating).isEqualTo(3)
        assertThat(mine.product!!.id.value).isEqualTo("T1")
        assertThat(writing.eligibility("m", "T1").review!!.title).isEqualTo("그럭저럭")
    }

    @Test
    fun `취소한 주문은 구매가 아니고, 시연 회원의 학습 데이터 구매는 구매로 본다`() {
        cartOf("m", "T1" to 1)
        val order = ordering.place(PlaceOrderCommand("m")).order
        ordering.cancel("m", order.id)
        fulfillment.advanceDue(Instant.now().plus(Duration.ofHours(1)))
        demo["demo"] = setOf("C1")

        assertThat(writing.eligibility("m", "T1").canWrite()).isFalse()
        assertThat(writing.eligibility("demo", "C1").canWrite()).isTrue()
    }

    @Test
    fun `배송 단계는 시간이 지나면 넘어가고, 배송이 시작된 주문이나 남의 주문은 취소할 수 없다`() {
        cartOf("m", "T1" to 1, "C1" to 1)
        val first = ordering.place(PlaceOrderCommand("m", listOf("T1"))).order
        val second = ordering.place(PlaceOrderCommand("m", listOf("C1"))).order

        assertThat(fulfillment.advanceDue(first.placedAt.plus(Duration.ofMinutes(3)))).isEqualTo(2)
        assertThat(ordering.orders("m").map { it.order.status }).containsOnly(OrderStatus.SHIPPING)
        assertThatThrownBy { ordering.cancel("m", first.id) }.isInstanceOf(OrderException.NotCancellable::class.java)
        assertThatThrownBy { ordering.cancel("other", second.id) }.isInstanceOf(OrderException.OrderNotFound::class.java)
    }

    @Test
    fun `결제하기는 결제 대기 주문만 만들고, 서버 승인이 끝나야 주문 완료가 되며 장바구니에서 빠진다`() {
        cartOf("m", "T1" to 2, "C1" to 1)

        val pending = ordering.checkout(PlaceOrderCommand("m", listOf("T1", "C1"))).order
        assertThat(pending.status).isEqualTo(OrderStatus.PENDING_PAYMENT)
        assertThat(pending.totalKrw()).isEqualTo(650_000)
        assertThat(pending.orderName()).endsWith(" 외 1건")
        assertThat(ordering.orders("m")).isEmpty()                                   // 결제 전에는 주문 내역에 없다
        assertThat(carts.findById("m")!!.lines()).hasSize(2)                        // 장바구니도 그대로
        assertThat(fulfillment.advanceDue(Instant.now().plus(Duration.ofHours(1)))).isZero() // 배송도 진행되지 않는다

        val paid = ordering.confirmPayment(ConfirmPaymentCommand("m", pending.id, "pk_1", 650_000)).order

        assertThat(paid.status).isEqualTo(OrderStatus.PLACED)
        assertThat(paid.paymentKey).isEqualTo("pk_1")
        assertThat(payments.confirmed).containsExactly(Triple("pk_1", pending.id, 650_000L))
        assertThat(carts.findById("m")!!.lines()).isEmpty()
        assertThat(ordering.orders("m").single().order.id).isEqualTo(pending.id)
        // 성공 화면을 새로고침해도 다시 승인하지 않는다
        ordering.confirmPayment(ConfirmPaymentCommand("m", pending.id, "pk_1", 650_000))
        assertThat(payments.confirmed).hasSize(1)
    }

    @Test
    fun `결제 금액이 주문 금액과 다르면 토스에 승인을 요청하지 않는다`() {
        cartOf("m", "T1" to 1)
        val pending = ordering.checkout(PlaceOrderCommand("m")).order

        assertThatThrownBy { ordering.confirmPayment(ConfirmPaymentCommand("m", pending.id, "pk_1", 1_000)) }
            .isInstanceOf(OrderException.AmountMismatch::class.java)
        assertThatThrownBy { ordering.confirmPayment(ConfirmPaymentCommand("other", pending.id, "pk_1", 300_000)) }
            .isInstanceOf(OrderException.OrderNotFound::class.java)
        assertThat(payments.confirmed).isEmpty()
        assertThat(orders.findById(pending.id)!!.status).isEqualTo(OrderStatus.PENDING_PAYMENT)
    }

    @Test
    fun `토스가 승인을 거절하면 결제 대기로 남고 장바구니도 그대로다`() {
        cartOf("m", "T1" to 1)
        val pending = ordering.checkout(PlaceOrderCommand("m")).order
        payments.reject = OrderException.PaymentRejected("REJECT_CARD_COMPANY", "카드사에서 거절했어요")

        assertThatThrownBy { ordering.confirmPayment(ConfirmPaymentCommand("m", pending.id, "pk_1", 300_000)) }
            .isInstanceOf(OrderException.PaymentRejected::class.java)
        assertThat(orders.findById(pending.id)!!.status).isEqualTo(OrderStatus.PENDING_PAYMENT)
        assertThat(carts.findById("m")!!.lines()).hasSize(1)
    }

    @Test
    fun `가격 모르는 상품만 고르면 결제할 수 없고, 결제한 주문을 취소하면 결제도 취소한다`() {
        cartOf("m", "T1" to 1, "C2" to 1)
        assertThatThrownBy { ordering.checkout(PlaceOrderCommand("m", listOf("C2"))) }
            .isInstanceOf(OrderException.NothingToPay::class.java)

        val pending = ordering.checkout(PlaceOrderCommand("m", listOf("T1"))).order
        ordering.confirmPayment(ConfirmPaymentCommand("m", pending.id, "pk_9", 300_000))
        ordering.cancel("m", pending.id)

        assertThat(payments.cancelled).containsExactly("pk_9")
    }

    @Test
    fun `리뷰를 지우면 목록에서 빠지고, 없는 리뷰는 지울 수 없다`() {
        demo["demo"] = setOf("C1")
        writing.write(WriteReviewCommand("demo", "C1", 4, "편해요", "앉기 편하고 가벼워요"))

        writing.delete("demo", "C1")

        assertThat(writing.myReviews("demo")).isEmpty()
        assertThat(hidden.hidden).containsExactly("demo" to "C1")
        assertThatThrownBy { writing.delete("demo", "C1") }.isInstanceOf(ReviewException.ReviewNotFound::class.java)
    }

    @Test
    fun `시연 회원은 고치지 않은 학습 데이터 리뷰도 지울 수 있고, 산 상품이라 다시 쓸 수 있다`() {
        demo["demo"] = setOf("C1")

        writing.delete("demo", "C1")

        assertThat(hidden.hidden).containsExactly("demo" to "C1")
        assertThat(writing.eligibility("demo", "C1").canWrite()).isTrue()
        assertThatThrownBy { writing.delete("demo", "C2") }.isInstanceOf(ReviewException.ReviewNotFound::class.java)
    }
}

private class HiddenReviews : DemoReviewHidingPort {
    val hidden = mutableSetOf<Pair<String, String>>()
    override fun isHidden(memberId: String, itemId: String) = (memberId to itemId) in hidden
    override fun hide(memberId: String, itemId: String) {
        hidden += memberId to itemId
    }
}

private class Payments : PaymentGatewayPort {
    val confirmed = mutableListOf<Triple<String, String, Long>>()
    val cancelled = mutableListOf<String>()
    var reject: OrderException? = null
    override fun confirm(paymentKey: String, orderId: String, amountKrw: Long) {
        reject?.let { throw it }
        confirmed += Triple(paymentKey, orderId, amountKrw)
    }
    override fun cancel(paymentKey: String, reason: String) {
        cancelled += paymentKey
    }
}

private class Carts : CartRepository {
    private val store = mutableMapOf<String, Cart>()
    override fun save(cart: Cart): Cart = cart.also { store[it.memberId] = it }
    override fun findById(memberId: String): Cart? = store[memberId]
}

private class Orders : OrderRepository {
    private val store = mutableListOf<Order>()
    override fun save(order: Order): Order = order.also { store += it }
    override fun findById(orderId: String): Order? = store.firstOrNull { it.id == orderId }
    override fun findByMemberIdOrderByPlacedAtDesc(memberId: String): List<Order> =
        store.filter { it.memberId == memberId }.sortedByDescending { it.placedAt }
    override fun findByStatusIn(statuses: Collection<OrderStatus>): List<Order> = store.filter { it.status in statuses }
    override fun existsByMemberIdAndStatusAndLines_ItemId(memberId: String, status: OrderStatus, itemId: String): Boolean =
        store.any { it.memberId == memberId && it.status == status && it.contains(itemId) }
}

private class Reviews : MemberReviewRepository {
    private val store = mutableListOf<MemberReview>()
    override fun save(review: MemberReview): MemberReview = review.also { store += it }
    override fun delete(review: MemberReview) {
        store.remove(review)
    }
    override fun findByMemberIdAndItemId(memberId: String, itemId: String): MemberReview? =
        store.firstOrNull { it.memberId == memberId && it.itemId == itemId }
    override fun findByMemberIdOrderByUpdatedAtDesc(memberId: String): List<MemberReview> =
        store.filter { it.memberId == memberId }.sortedByDescending { it.updatedAt }
}
