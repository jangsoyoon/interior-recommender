package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.ReviewerAccountUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductReviewQueryPort
import com.swacademy.interior.recommendation.application.port.out.ReviewerAccountRepository
import com.swacademy.interior.recommendation.application.port.out.ReviewerDirectoryPort
import com.swacademy.interior.recommendation.application.port.out.ReviewerScores
import com.swacademy.interior.recommendation.application.port.out.ReviewerTastePort
import com.swacademy.interior.recommendation.application.service.ExploreReviewersService
import com.swacademy.interior.recommendation.application.service.ReviewerAccountService
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductReview
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.Review
import com.swacademy.interior.recommendation.domain.ReviewerAccount
import com.swacademy.interior.recommendation.domain.ReviewerKey
import com.swacademy.interior.recommendation.domain.ReviewerModel
import com.swacademy.interior.recommendation.domain.ReviewSort
import com.swacademy.interior.recommendation.domain.ReviewSummary
import com.swacademy.interior.recommendation.domain.ReviewerSummary
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Instant

/** 시연 회원 ↔ 리뷰어 연결과 첫 화면 취향. UseCase 인터페이스 기준으로만 테스트한다. */
class ReviewerAccountUseCaseTest {

    private val products = FakeProductRepository().apply { save(product("T1", TABLES), product("T2", TABLES), product("T3", TABLES)) }
    private val directory = Directory()
    private val accounts = Accounts()
    private val taste = object : ReviewerTastePort {
        override fun topFor(model: ReviewerModel, reviewerId: String, limit: Int, exclude: Set<ProductId>) =
            ReviewerScores(listOf(ProductId("T2") to 2.0, ProductId("T3") to 1.0).filter { it.first !in exclude }, "m1")

        override fun similarReviewers(model: ReviewerModel, reviewerId: String, limit: Int) = emptyList<Pair<String, Double>>()
    }
    /** 상품 리뷰로 적재된 본문: U1 의 T1 리뷰만 */
    private val productReviews = object : ProductReviewQueryPort {
        override fun summaryOf(itemId: ProductId) = ReviewSummary.EMPTY
        override fun page(itemId: ProductId, sort: ReviewSort, limit: Int, offset: Int) = emptyList<ProductReview>()
        override fun bodiesOf(reviewerId: String, itemIds: Collection<ProductId>) =
            if (reviewerId == "U1") mapOf(ProductId("T1") to "sturdy and nice").filterKeys { it in itemIds } else emptyMap()
    }
    private val useCase: ReviewerAccountUseCase =
        ReviewerAccountService(directory, accounts, ExploreReviewersService(directory, taste, products), products, productReviews)

    private val room = ReviewerKey(ReviewerModel.ROOM, "U1")

    @Test
    fun `연결한 회원은 리뷰한 상품과 그 사람 사용자 벡터 추천을 받는다`() {
        directory.add(room, Review(ProductId("T1"), 5.0, "good", Instant.EPOCH))
        useCase.link("m1", room)

        val taste = useCase.tasteOf("m1")!!

        assertThat(taste.reviewer.id).isEqualTo("U1")
        assertThat(taste.history.map { it.product.id.value }).containsExactly("T1")
        assertThat(taste.recommendations.map { it.product.id.value }).containsExactly("T2", "T3")
    }

    @Test
    fun `같은 연결을 다시 해도 그대로다`() {
        directory.add(room)

        useCase.link("m1", room)
        useCase.link("m1", room)

        assertThat(accounts.store).hasSize(1)
    }

    @Test
    fun `체험 데이터에 없는 리뷰어는 연결할 수 없다`() {
        directory.add(room)

        assertThatThrownBy { useCase.link("m1", ReviewerKey(ReviewerModel.DINING, "U1")) }
            .isInstanceOf(RecommendationException.ReviewerNotFound::class.java)
        assertThatThrownBy { useCase.link("m1", ReviewerKey(ReviewerModel.ROOM, "U9")) }
            .isInstanceOf(RecommendationException.ReviewerNotFound::class.java)
        assertThat(accounts.store).isEmpty()
    }

    @Test
    fun `한 리뷰어는 한 회원에게만, 한 회원은 한 리뷰어에게만`() {
        val other = ReviewerKey(ReviewerModel.ROOM, "U2")
        directory.add(room)
        directory.add(other)
        useCase.link("m1", room)

        assertThatThrownBy { useCase.link("m2", room) }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy { useCase.link("m1", other) }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `마이페이지 리뷰는 최근 순이고 카탈로그에 없는 상품은 빠지며, 연결이 없으면 빈 목록`() {
        directory.add(
            room,
            Review(ProductId("T1"), 5.0, "old", Instant.ofEpochSecond(10)),
            Review(ProductId("GONE"), 4.0, "gone", Instant.ofEpochSecond(20)),
            Review(ProductId("T2"), 3.0, "new", Instant.ofEpochSecond(30)),
        )
        useCase.link("m1", room)

        assertThat(useCase.reviewsOf("m1").map { it.review.title }).containsExactly("new", "old")
        // 본문은 상품 리뷰로 적재된 것만 채운다 (고치기 창에 미리 넣는 값)
        assertThat(useCase.reviewsOf("m1").map { it.body }).containsExactly(null, "sturdy and nice")
        assertThat(useCase.reviewsOf("kakao-member")).isEmpty()
    }

    @Test
    fun `연결이 없거나 체험 데이터가 꺼지면 null`() {
        directory.add(room)
        useCase.link("m1", room)

        assertThat(useCase.tasteOf("kakao-member")).isNull()
        directory.enabled = false
        assertThat(useCase.tasteOf("m1")).isNull()
    }
}

private class Directory : ReviewerDirectoryPort {
    var enabled = true
    private val store = mutableMapOf<ReviewerKey, List<Review>>()

    fun add(key: ReviewerKey, vararg reviews: Review) {
        store[key] = reviews.toList()
    }

    override fun isEnabled() = enabled
    override fun summary(model: ReviewerModel, reviewerId: String) =
        store[ReviewerKey(model, reviewerId)]?.let { ReviewerSummary(reviewerId, model, it.size, Instant.EPOCH, Instant.EPOCH) }
    override fun reviewsOf(model: ReviewerModel, reviewerId: String) = store[ReviewerKey(model, reviewerId)].orEmpty()
    override fun sample(model: ReviewerModel?, minReviews: Int, limit: Int, seed: Long) = emptyList<ReviewerSummary>()
}

private class Accounts : ReviewerAccountRepository {
    val store = mutableMapOf<String, ReviewerAccount>()
    override fun save(account: ReviewerAccount) = account.also { store[it.memberId] = it }
    override fun findByMemberId(memberId: String) = store[memberId]
    override fun findByReviewer(reviewer: ReviewerKey) = store.values.firstOrNull { it.isSameReviewer(reviewer) }
}
