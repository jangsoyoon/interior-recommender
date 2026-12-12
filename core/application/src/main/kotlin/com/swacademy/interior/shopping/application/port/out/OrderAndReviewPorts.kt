package com.swacademy.interior.shopping.application.port.out

import com.swacademy.interior.shopping.domain.MemberReview
import com.swacademy.interior.shopping.domain.Order
import com.swacademy.interior.shopping.domain.OrderStatus
import org.springframework.data.repository.Repository

/** 주문 저장소. Spring Data JPA가 직접 구현한다 */
interface OrderRepository : Repository<Order, String> {
    fun save(order: Order): Order

    fun findById(orderId: String): Order?

    /** 최근 주문 순 */
    fun findByMemberIdOrderByPlacedAtDesc(memberId: String): List<Order>

    /** 배송을 따라갈 주문 (주문 완료·상품 준비중·배송중) */
    fun findByStatusIn(statuses: Collection<OrderStatus>): List<Order>

    /** 이 상품이 든 주문이 그 상태로 있는지 (구매 확인: 배송 완료된 주문) */
    fun existsByMemberIdAndStatusAndLines_ItemId(memberId: String, status: OrderStatus, itemId: String): Boolean
}

/** 회원 리뷰 저장소. Spring Data JPA가 직접 구현한다 */
interface MemberReviewRepository : Repository<MemberReview, String> {
    fun save(review: MemberReview): MemberReview

    fun delete(review: MemberReview)

    fun findByMemberIdAndItemId(memberId: String, itemId: String): MemberReview?

    /** 최근에 쓰거나 고친 순 */
    fun findByMemberIdOrderByUpdatedAtDesc(memberId: String): List<MemberReview>
}

/**
 * 시연 회원(학습 데이터 리뷰어)의 구매 상품. 학습 데이터는 "산 상품에 남긴 리뷰"라 그 상품들을 산 것으로 본다.
 * 추천 맥락의 리뷰어 연결을 실행 모듈의 다리가 읽어 넘긴다. 시연 회원이 아니면 빈 집합
 */
fun interface DemoPurchasePort {
    fun purchasedItemIds(memberId: String): Set<String>
}

/**
 * 시연 회원이 지운 학습 데이터 리뷰. 학습 데이터(원본)는 그대로 두고 "이 회원은 이 상품 리뷰를 지웠다"만 남긴다.
 * 지운 리뷰는 내 리뷰·상품 리뷰 목록에서 빠지고, 구매 기록에는 산 상품으로 남는다 (다시 리뷰를 쓸 수 있다)
 */
interface DemoReviewHidingPort {
    fun isHidden(memberId: String, itemId: String): Boolean

    fun hide(memberId: String, itemId: String)
}
