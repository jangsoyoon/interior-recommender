package com.swacademy.interior.shopping.application.port.`in`

import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.shopping.domain.MemberReview
import com.swacademy.interior.shopping.domain.Order
import java.time.Instant

/**
 * 주문: 장바구니에서 고른 상품(비우면 전부)을 주문하고 장바구니에서 뺀다.
 * 결제는 아직 없다 (토스 결제를 붙이면 결제 승인 뒤에 주문 완료가 된다)
 */
interface OrderUseCase {
    /** 장바구니가 비었거나 고른 상품이 장바구니에 없으면 OrderException.EmptyOrder */
    fun place(command: PlaceOrderCommand): OrderView

    /** 최근 주문 순 */
    fun orders(memberId: String): List<OrderView>

    /** 배송 전까지만. 내 주문이 아니면 OrderException.OrderNotFound, 배송이 시작됐으면 OrderException.NotCancellable */
    fun cancel(memberId: String, orderId: String): OrderView
}

/**
 * 시연용 배송 진행: 실제 택배 연동이 없어서, 주문 뒤 지난 시간만큼 상품 준비 → 배송중 → 배송 완료로 넘긴다.
 * 실행 모듈의 스케줄러가 주기적으로 부른다 (택배 연동을 붙이면 이 자리를 배송 조회 결과로 바꾼다)
 */
interface OrderFulfillmentUseCase {
    /** 단계가 바뀐 주문 수 */
    fun advanceDue(now: Instant): Int
}

data class PlaceOrderCommand(
    val memberId: String,
    /** 주문할 상품 (장바구니에서 체크한 것). 비우면 장바구니 전부 */
    val itemIds: List<String> = emptyList(),
)

/** 주문 + 그 상품들의 지금 카탈로그 정보 (사진). 카탈로그에서 빠진 상품은 products 에 없다 */
class OrderView(val order: Order, val products: Map<String, Product>)

/**
 * 상품 리뷰 쓰기: 산 상품에만 (배송 완료된 주문의 상품 + 시연 회원의 학습 데이터 구매).
 * 한 상품에 하나: 다시 쓰면 고친다
 */
interface ReviewWritingUseCase {
    /** 이 상품에 리뷰를 쓸 수 있는지와 이미 쓴 리뷰 */
    fun eligibility(memberId: String, itemId: String): ReviewEligibility

    /** 사지 않은 상품이면 ReviewException.NotPurchased */
    fun write(command: WriteReviewCommand): MemberReview

    /** 쓴 리뷰가 없으면 ReviewException.ReviewNotFound */
    fun delete(memberId: String, itemId: String)

    /** 내가 쓴 리뷰 (최근 순) */
    fun myReviews(memberId: String): List<WrittenReview>
}

data class WriteReviewCommand(
    val memberId: String,
    val itemId: String,
    val rating: Int,
    val title: String,
    val body: String,
)

class ReviewEligibility(val purchased: Boolean, val review: MemberReview?) {
    fun canWrite(): Boolean = purchased
}

class WrittenReview(val review: MemberReview, val product: Product?)
