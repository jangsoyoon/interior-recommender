package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.recommendation.application.port.out.ProductReviewQueryPort
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ReviewSort
import com.swacademy.interior.shopping.application.port.out.DemoReviewHidingPort
import com.swacademy.interior.shopping.application.port.out.MemberReviewRepository
import com.swacademy.interior.shopping.application.port.out.OrderRepository
import com.swacademy.interior.shopping.domain.MemberReview
import com.swacademy.interior.shopping.domain.Order
import com.swacademy.interior.shopping.domain.OrderLine
import com.swacademy.interior.shopping.domain.OrderStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

/** 주문(구매 확인 쿼리)과 회원 리뷰가 상품 리뷰 목록 맨 앞에 섞이는지 실제 PostgreSQL에서 확인한다 */
@SpringBootTest(classes = [CatalogPersistenceIntegrationTest.TestApplication::class])
class OrderAndReviewPersistenceIntegrationTest {

    @Autowired lateinit var members: MemberRepository
    @Autowired lateinit var orders: OrderRepository
    @Autowired lateinit var memberReviews: MemberReviewRepository
    @Autowired lateinit var productReviews: ProductReviewQueryPort
    @Autowired lateinit var tx: TransactionTemplate
    @Autowired lateinit var jdbc: JdbcTemplate
    @Autowired lateinit var hiding: DemoReviewHidingPort

    private fun member() = members.save(Member.joinWithEmail("주문" + UUID.randomUUID().toString().take(8))).id

    @Test
    fun `주문 줄의 상품으로 구매를 확인하고, 취소하면 구매가 아니다`() {
        val m = member()
        val item = "ORD" + UUID.randomUUID().toString().take(6)
        val order = orders.save(Order.place(m, listOf(OrderLine(item, "식탁", 300_000, 1))))

        assertThat(orders.existsByMemberIdAndStatusAndLines_ItemId(m, OrderStatus.PLACED, item)).isTrue()
        assertThat(orders.findByMemberIdOrderByPlacedAtDesc(m).single().lines().single().name).isEqualTo("식탁")

        tx.executeWithoutResult { orders.findById(order.id)!!.cancel() }
        assertThat(orders.existsByMemberIdAndStatusAndLines_ItemId(m, OrderStatus.PLACED, item)).isFalse()
    }

    @Test
    fun `회원 리뷰는 닉네임·구매 인증으로 상품 리뷰 목록 맨 앞에 오고 요약에 더해진다`() {
        val m = member()
        val item = "REV" + UUID.randomUUID().toString().take(6)
        memberReviews.save(MemberReview.write(m, item, 4, "좋아요", "튼튼하고 예뻐요 추천해요"))

        val page = productReviews.page(ProductId(item), ReviewSort.RATING_LOW, 10, 0)

        assertThat(page).hasSize(1)
        assertThat(page.single().verified).isTrue()
        assertThat(page.single().displayName()).startsWith("주문")
        assertThat(productReviews.summaryOf(ProductId(item)).count).isEqualTo(1)
    }

    @Test
    fun `시연 회원이 자기 학습 데이터 리뷰를 고치면 원래 리뷰는 목록·요약에서 빠지고 본문은 고치기 전에 읽을 수 있다`() {
        val m = member()
        val reviewer = "RV" + UUID.randomUUID().toString().take(8)
        val item = "DSR" + UUID.randomUUID().toString().take(6)
        jdbc.update("insert into reviewer_account (member_id, model, reviewer_id, linked_at) values (?, 'DINING', ?, now())", m, reviewer)
        jdbc.update(
            "insert into product_review (item_id, reviewer_id, rating, title, body, reviewed_at) values (?, ?, 2, 'Meh', 'original body', now())",
            item, reviewer,
        )
        jdbc.update(
            "insert into product_review (item_id, reviewer_id, rating, title, body, reviewed_at) values (?, 'OTHER', 5, 'Great', 'other body', now())",
            item,
        )

        assertThat(productReviews.bodiesOf(reviewer, listOf(ProductId(item)))).containsEntry(ProductId(item), "original body")
        assertThat(productReviews.summaryOf(ProductId(item)).count).isEqualTo(2)

        memberReviews.save(MemberReview.write(m, item, 4, "고쳤어요", "써 보니 생각보다 괜찮아요"))

        val page = productReviews.page(ProductId(item), ReviewSort.RECENT, 10, 0)
        assertThat(page.map { it.title }).containsExactly("고쳤어요", "Great")
        assertThat(productReviews.summaryOf(ProductId(item)).count).isEqualTo(2)
        cleanUp(item)
    }

    @Test
    fun `시연 회원이 학습 데이터 리뷰를 지우면 목록·요약에서 빠지고 숨긴 상품으로 남는다`() {
        val m = member()
        val reviewer = "RV" + UUID.randomUUID().toString().take(8)
        val item = "DSH" + UUID.randomUUID().toString().take(6)
        jdbc.update("insert into reviewer_account (member_id, model, reviewer_id, linked_at) values (?, 'DINING', ?, now())", m, reviewer)
        jdbc.update(
            "insert into product_review (item_id, reviewer_id, rating, title, body, reviewed_at) values (?, ?, 2, 'Meh', 'original body', now())",
            item, reviewer,
        )
        jdbc.update(
            "insert into product_review (item_id, reviewer_id, rating, title, body, reviewed_at) values (?, 'OTHER', 5, 'Great', 'other body', now())",
            item,
        )

        hiding.hide(m, item)
        hiding.hide(m, item)

        assertThat(hiding.isHidden(m, item)).isTrue()
        assertThat(productReviews.hiddenItemIds(m)).containsExactly(ProductId(item))
        assertThat(productReviews.page(ProductId(item), ReviewSort.RECENT, 10, 0).map { it.title }).containsExactly("Great")
        assertThat(productReviews.summaryOf(ProductId(item)).count).isEqualTo(1)
        cleanUp(item)
    }

    /** 다른 테스트의 리뷰 적재기는 product_review 줄 수로 다시 적재할지 정하므로, 넣은 리뷰를 지워 둔다 */
    private fun cleanUp(item: String) {
        jdbc.update("delete from product_review where item_id = ?", item)
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { "jdbc:tc:postgresql:16-alpine:///interior" }
        }
    }
}
