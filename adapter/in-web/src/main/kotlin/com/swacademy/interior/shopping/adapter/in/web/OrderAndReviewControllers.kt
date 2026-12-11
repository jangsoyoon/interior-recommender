package com.swacademy.interior.shopping.adapter.`in`.web

import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.adapter.`in`.web.ProductSummaryResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.toSummary
import com.swacademy.interior.shopping.application.port.`in`.ConfirmPaymentCommand
import com.swacademy.interior.shopping.application.port.`in`.OrderUseCase
import com.swacademy.interior.shopping.application.port.`in`.OrderView
import com.swacademy.interior.shopping.application.port.`in`.PlaceOrderCommand
import com.swacademy.interior.shopping.application.port.`in`.ReviewWritingUseCase
import com.swacademy.interior.shopping.application.port.`in`.WriteReviewCommand
import com.swacademy.interior.shopping.domain.MemberReview
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/**
 * 주문 (토스페이먼츠 결제를 거친다)
 *  POST /api/v1/me/orders/checkout { itemIds: [...] }  장바구니에서 고른 상품(비우면 전부)으로 결제 대기 주문 → 결제창에 넘길 값
 *  POST /api/v1/me/orders/{orderId}/payment/confirm { paymentKey, amount }
 *       결제창 성공 주소로 돌아온 결제를 서버에서 최종 승인 (금액이 주문 금액과 같아야 한다). 주문 완료가 된다
 *  GET  /api/v1/me/orders                     최근 주문 순 (결제 대기 주문은 빠진다)
 *  POST /api/v1/me/orders/{orderId}/cancel    배송 시작 전까지 취소 (결제도 취소)
 */
@RestController
@RequestMapping("/api/v1/me/orders")
class OrderController(
    private val ordering: OrderUseCase,
) {
    @PostMapping("/checkout")
    fun checkout(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @Valid @RequestBody body: PlaceOrderRequest,
    ): CheckoutResponse {
        val view = ordering.checkout(PlaceOrderCommand(principal.memberId, body.itemIds.orEmpty()))
        return CheckoutResponse(view.order.id, view.order.orderName(), view.order.totalKrw(), view.toResponse().lines)
    }

    @PostMapping("/{orderId}/payment/confirm")
    fun confirmPayment(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable orderId: String,
        @Valid @RequestBody body: ConfirmPaymentRequest,
    ): OrderResponse =
        ordering.confirmPayment(ConfirmPaymentCommand(principal.memberId, orderId, body.paymentKey, body.amount)).toResponse()

    @GetMapping
    fun orders(@AuthenticationPrincipal principal: MemberPrincipal): List<OrderResponse> =
        ordering.orders(principal.memberId).map { it.toResponse() }

    /** 주문 취소 (배송 시작 전까지) */
    @PostMapping("/{orderId}/cancel")
    fun cancel(@AuthenticationPrincipal principal: MemberPrincipal, @PathVariable orderId: String): OrderResponse =
        ordering.cancel(principal.memberId, orderId).toResponse()
}

/**
 * 상품 리뷰 쓰기 (산 상품에만)
 *  GET    /api/v1/me/product-reviews              내가 쓴 리뷰
 *  GET    /api/v1/me/product-reviews/{itemId}     쓸 수 있는지 + 이미 쓴 리뷰
 *  PUT    /api/v1/me/product-reviews/{itemId}     쓰기·고치기 { rating, title, body }
 *  DELETE /api/v1/me/product-reviews/{itemId}
 */
@RestController
@RequestMapping("/api/v1/me/product-reviews")
class ReviewWritingController(
    private val writing: ReviewWritingUseCase,
) {
    @GetMapping
    fun mine(@AuthenticationPrincipal principal: MemberPrincipal): List<WrittenReviewResponse> =
        writing.myReviews(principal.memberId).map { WrittenReviewResponse(it.review.toResponse(), it.product?.toSummary()) }

    @GetMapping("/{itemId}")
    fun eligibility(@AuthenticationPrincipal principal: MemberPrincipal, @PathVariable itemId: String): ReviewEligibilityResponse {
        val e = writing.eligibility(principal.memberId, itemId)
        return ReviewEligibilityResponse(e.canWrite(), e.review?.toResponse())
    }

    @PutMapping("/{itemId}")
    fun write(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable itemId: String,
        @Valid @RequestBody body: WriteReviewRequest,
    ): MyReviewResponse =
        writing.write(WriteReviewCommand(principal.memberId, itemId, body.rating, body.title, body.body)).toResponse()

    @DeleteMapping("/{itemId}")
    fun delete(@AuthenticationPrincipal principal: MemberPrincipal, @PathVariable itemId: String): ResponseEntity<Void> {
        writing.delete(principal.memberId, itemId)
        return ResponseEntity.noContent().build()
    }
}

data class PlaceOrderRequest(@field:Size(max = 100) val itemIds: List<String>? = null)

/** 결제창(토스 결제위젯)에 넘길 값. orderId 가 토스 주문번호가 된다. lines 는 주문서에 보일 상품 */
data class CheckoutResponse(val orderId: String, val orderName: String, val amountKrw: Long, val lines: List<OrderLineResponse>)

/** 결제창 성공 주소의 쿼리 값 그대로 */
data class ConfirmPaymentRequest(
    @field:NotBlank @field:Size(max = 200) val paymentKey: String,
    @field:Positive val amount: Long,
)

data class OrderResponse(
    val orderId: String,
    /** PENDING_PAYMENT(결제 대기, 목록에는 없음) · PLACED(주문 완료) · PREPARING(상품 준비중) · SHIPPING(배송중) · DELIVERED(배송 완료) · CANCELLED */
    val status: String,
    val placedAt: Instant,
    val shippedAt: Instant?,
    val deliveredAt: Instant?,
    val cancelledAt: Instant?,
    val cancellable: Boolean,
    val totalKrw: Long,
    val lines: List<OrderLineResponse>,
)

data class OrderLineResponse(
    val itemId: String,
    /** 주문할 때의 이름·가격 */
    val name: String,
    val unitPriceKrw: Int,
    val quantity: Int,
    /** 지금 카탈로그의 상품 (사진·품목). 카탈로그에서 빠졌으면 null */
    val product: ProductSummaryResponse?,
)

private fun OrderView.toResponse() = OrderResponse(
    orderId = order.id,
    status = order.status.name,
    placedAt = order.placedAt,
    shippedAt = order.shippedAt,
    deliveredAt = order.deliveredAt,
    cancelledAt = order.cancelledAt,
    cancellable = order.isCancellable(),
    totalKrw = order.totalKrw(),
    lines = order.lines().map { OrderLineResponse(it.itemId, it.name, it.unitPriceKrw, it.quantity, products[it.itemId]?.toSummary()) },
)

data class WriteReviewRequest(
    @field:Min(1) @field:Max(5) val rating: Int,
    @field:Size(min = 1, max = 60) val title: String,
    @field:Size(min = 10, max = 2000) val body: String,
)

data class MyReviewResponse(
    val itemId: String,
    val rating: Int,
    val title: String,
    val body: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)

private fun MemberReview.toResponse() = MyReviewResponse(itemId, rating, title, body, createdAt, updatedAt)

data class ReviewEligibilityResponse(val canWrite: Boolean, val review: MyReviewResponse?)

data class WrittenReviewResponse(val review: MyReviewResponse, val product: ProductSummaryResponse?)
