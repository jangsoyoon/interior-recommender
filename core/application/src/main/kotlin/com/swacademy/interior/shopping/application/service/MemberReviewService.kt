package com.swacademy.interior.shopping.application.service

import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.ReviewEligibility
import com.swacademy.interior.shopping.application.port.`in`.ReviewWritingUseCase
import com.swacademy.interior.shopping.application.port.`in`.WriteReviewCommand
import com.swacademy.interior.shopping.application.port.`in`.WrittenReview
import com.swacademy.interior.shopping.application.port.out.DemoPurchasePort
import com.swacademy.interior.shopping.application.port.out.DemoReviewHidingPort
import com.swacademy.interior.shopping.application.port.out.MemberReviewRepository
import com.swacademy.interior.shopping.application.port.out.OrderRepository
import com.swacademy.interior.shopping.domain.MemberReview
import com.swacademy.interior.shopping.domain.OrderStatus
import com.swacademy.interior.shopping.domain.ReviewException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class MemberReviewService(
    private val reviews: MemberReviewRepository,
    private val orders: OrderRepository,
    private val demoPurchases: DemoPurchasePort,
    private val products: ProductRepository,
    private val demoReviews: DemoReviewHidingPort,
) : ReviewWritingUseCase {

    @Transactional(readOnly = true)
    override fun eligibility(memberId: String, itemId: String): ReviewEligibility =
        ReviewEligibility(purchased(memberId, itemId), reviews.findByMemberIdAndItemId(memberId, itemId))

    override fun write(command: WriteReviewCommand): MemberReview {
        if (!purchased(command.memberId, command.itemId)) throw ReviewException.NotPurchased(command.itemId)
        val existing = reviews.findByMemberIdAndItemId(command.memberId, command.itemId)
        if (existing != null) {
            existing.edit(command.rating, command.title, command.body)
            return existing
        }
        return reviews.save(MemberReview.write(command.memberId, command.itemId, command.rating, command.title, command.body))
    }

    /**
     * 내 리뷰를 지운다. 직접 쓴 리뷰는 지우고, 시연 회원의 학습 데이터 리뷰(고쳤든 안 고쳤든)는 숨긴다.
     * 둘 다 없으면(이미 지웠으면) ReviewNotFound
     */
    override fun delete(memberId: String, itemId: String) {
        val review = reviews.findByMemberIdAndItemId(memberId, itemId)
        val datasetReview = itemId in demoPurchases.purchasedItemIds(memberId) && !demoReviews.isHidden(memberId, itemId)
        if (review == null && !datasetReview) throw ReviewException.ReviewNotFound(itemId)
        review?.let(reviews::delete)
        if (datasetReview) demoReviews.hide(memberId, itemId)
    }

    @Transactional(readOnly = true)
    override fun myReviews(memberId: String): List<WrittenReview> {
        val list = reviews.findByMemberIdOrderByUpdatedAtDesc(memberId)
        val byId = products.findAllByIds(list.map { ProductId(it.itemId) }).associateBy { it.id.value }
        return list.map { WrittenReview(it, byId[it.itemId]) }
    }

    /** 산 상품: 배송 완료된 주문에 들어 있거나, 시연 회원의 학습 데이터 구매 상품 */
    private fun purchased(memberId: String, itemId: String): Boolean =
        orders.existsByMemberIdAndStatusAndLines_ItemId(memberId, OrderStatus.DELIVERED, itemId) ||
            itemId in demoPurchases.purchasedItemIds(memberId)
}
