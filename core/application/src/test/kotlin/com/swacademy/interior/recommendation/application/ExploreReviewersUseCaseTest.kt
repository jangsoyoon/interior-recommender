package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.ExploreReviewerQuery
import com.swacademy.interior.recommendation.application.port.`in`.ExploreReviewersUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SampleReviewersQuery
import com.swacademy.interior.recommendation.application.port.out.ReviewerDirectoryPort
import com.swacademy.interior.recommendation.application.port.out.ReviewerScores
import com.swacademy.interior.recommendation.application.port.out.ReviewerTastePort
import com.swacademy.interior.recommendation.application.service.ExploreReviewersService
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.Review
import com.swacademy.interior.recommendation.domain.ReviewerKey
import com.swacademy.interior.recommendation.domain.ReviewerModel
import com.swacademy.interior.recommendation.domain.ReviewerSummary
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Instant

private val RUGS = Category("Area Rugs")
private val LAMPS = Category("Ceiling Lights")

/** 리뷰어로 체험하기. UseCase 인터페이스 기준으로만 테스트한다. */
class ExploreReviewersUseCaseTest {

    private val products = FakeProductRepository().apply {
        save(product("T1", TABLES), product("T2", TABLES), product("C1", CHAIRS), product("C2", CHAIRS))
        save(*Array(5) { product("T${it + 3}", TABLES) })
        save(product("R1", RUGS), product("R2", RUGS), product("L1", LAMPS))
    }
    private val directory = FakeDirectory()
    private val taste = FakeTaste()
    private val useCase: ExploreReviewersUseCase = ExploreReviewersService(directory, taste, products)

    private fun at(day: Long) = Instant.ofEpochSecond(day * 86_400)

    private fun review(id: String, rating: Double? = 5.0, day: Long = 1) = Review(ProductId(id), rating, "", at(day))

    @Test
    fun `리뷰한 상품은 최근 순, 추천은 리뷰한 상품을 빼고 점수 순`() {
        directory.add("U1", ReviewerModel.DINING, Review(ProductId("T1"), 5.0, "great", at(1)), Review(ProductId("C1"), 4.0, "ok", at(2)))
        taste.scores = listOf(ProductId("T1") to 9.0, ProductId("C2") to 3.0, ProductId("T2") to 5.0)

        val result = useCase.explore(ExploreReviewerQuery(ReviewerModel.DINING, "U1", limit = 10))

        assertThat(result.history.map { it.product.id.value }).containsExactly("C1", "T1")
        assertThat(result.recommendations.map { it.product.id.value }).containsExactly("T2", "C2")
        assertThat(result.modelVersion).isEqualTo("m1")
        assertThat(taste.lastExclude).containsExactlyInAnyOrder(ProductId("T1"), ProductId("C1"))
    }

    @Test
    fun `카탈로그에 없는 상품은 건너뛰고 limit 개까지`() {
        directory.add("U1", ReviewerModel.ROOM, Review(ProductId("GONE"), 5.0, "x", at(1)))
        taste.scores = listOf(ProductId("NOPE") to 9.0, ProductId("T1") to 5.0, ProductId("T2") to 4.0)

        val result = useCase.explore(ExploreReviewerQuery(ReviewerModel.ROOM, "U1", limit = 1))

        assertThat(result.history).isEmpty()
        assertThat(result.recommendations.map { it.product.id.value }).containsExactly("T1")
    }

    @Test
    fun `없는 리뷰어나 다른 모델로 찾으면 ReviewerNotFound`() {
        directory.add("U1", ReviewerModel.DINING)

        assertThatThrownBy { useCase.explore(ExploreReviewerQuery(ReviewerModel.ROOM, "U1")) }
            .isInstanceOf(RecommendationException.ReviewerNotFound::class.java)
        assertThatThrownBy { useCase.explore(ExploreReviewerQuery(ReviewerModel.DINING, "U9")) }
            .isInstanceOf(RecommendationException.ReviewerNotFound::class.java)
    }

    @Test
    fun `둘러보기는 리뷰 수와 모델로 거르고, 체험 데이터가 꺼져 있으면 빈 목록`() {
        directory.add("A", ReviewerModel.DINING, *Array(6) { Review(ProductId("T1"), 5.0, "", at(it.toLong())) })
        directory.add("B", ReviewerModel.ROOM, *Array(6) { Review(ProductId("T1"), 5.0, "", at(it.toLong())) })
        directory.add("C", ReviewerModel.DINING, Review(ProductId("T1"), 5.0, "", at(1)))

        assertThat(useCase.sample(SampleReviewersQuery(ReviewerModel.DINING, minReviews = 5)).map { it.id }).containsExactly("A")
        directory.enabled = false
        assertThat(useCase.sample(SampleReviewersQuery())).isEmpty()
    }

    @Test
    fun `서비스 화면은 한 품목이 줄을 채우지 않게 품목마다 3개까지 앞에 둔다`() {
        directory.add("U1", ReviewerModel.ROOM, review("C1"))
        taste.scores = (3..7).map { ProductId("T$it") to 10.0 - it } + listOf(ProductId("R1") to 1.0, ProductId("L1") to 0.5)

        val raw = useCase.explore(ExploreReviewerQuery(ReviewerModel.ROOM, "U1", limit = 5))
        val diverse = useCase.explore(ExploreReviewerQuery(ReviewerModel.ROOM, "U1", limit = 5, diversify = true))

        assertThat(raw.recommendations.map { it.product.id.value }).containsExactly("T3", "T4", "T5", "T6", "T7")
        assertThat(diverse.recommendations.map { it.product.id.value }).containsExactly("T3", "T4", "T5", "R1", "L1")
    }

    @Test
    fun `비슷한 리뷰어들이 좋아한 상품은 내가 리뷰하지 않은 품목을, 가까운 사람의 평가를 더 무겁게 모은다`() {
        directory.add("ME", ReviewerModel.ROOM, review("T1"))
        directory.add("N1", ReviewerModel.ROOM, review("T2"), review("R1"), review("L1"))
        directory.add("N2", ReviewerModel.ROOM, review("R1"), review("R2", rating = 2.0))
        taste.neighbors = listOf("N1" to 0.9, "N2" to 0.5)

        val result = useCase.explore(ExploreReviewerQuery(ReviewerModel.ROOM, "ME", diversify = true))

        // R1: 0.9 + 0.5 (2명), L1: 0.9. T2 는 내가 리뷰한 식탁 품목이라 빠지고, 별 2개 R2 는 좋아한 게 아니라 뺀다
        assertThat(result.fromSimilar.map { it.product.id.value }).containsExactly("R1", "L1")
        assertThat(result.fromSimilar.first().likedBy).isEqualTo(2)
        assertThat(result.similarReviewers).isEqualTo(2)
    }

    @Test
    fun `비슷한 리뷰어 추천은 위 모델 추천과 겹치지 않는다`() {
        directory.add("ME", ReviewerModel.ROOM, review("T1"))
        directory.add("N1", ReviewerModel.ROOM, review("R1"), review("L1"))
        taste.neighbors = listOf("N1" to 0.9)
        taste.scores = listOf(ProductId("R1") to 3.0)

        val result = useCase.explore(ExploreReviewerQuery(ReviewerModel.ROOM, "ME", diversify = true))

        assertThat(result.recommendations.map { it.product.id.value }).containsExactly("R1")
        assertThat(result.fromSimilar.map { it.product.id.value }).containsExactly("L1")
    }
}

/** 학습 데이터 리뷰어 목록 (메모리). 모델과 리뷰어 ID 로 리뷰를 들고 있다 */
private class FakeDirectory : ReviewerDirectoryPort {
    var enabled = true
    private val store = linkedMapOf<ReviewerKey, List<Review>>()

    fun add(reviewerId: String, model: ReviewerModel, vararg reviews: Review) {
        store[ReviewerKey(model, reviewerId)] = reviews.sortedBy { it.reviewedAt }
    }

    override fun isEnabled() = enabled

    override fun summary(model: ReviewerModel, reviewerId: String) =
        store[ReviewerKey(model, reviewerId)]?.let { summaryOf(model, reviewerId, it) }

    override fun reviewsOf(model: ReviewerModel, reviewerId: String) = store[ReviewerKey(model, reviewerId)].orEmpty()

    override fun sample(model: ReviewerModel?, minReviews: Int, limit: Int, seed: Long): List<ReviewerSummary> =
        if (!enabled) emptyList()
        else store.filter { (key, reviews) -> (model == null || key.model == model) && reviews.size >= minReviews }
            .map { (key, reviews) -> summaryOf(key.model, key.reviewerId, reviews) }
            .take(limit)

    private fun summaryOf(model: ReviewerModel, reviewerId: String, reviews: List<Review>) = ReviewerSummary(
        reviewerId,
        model,
        reviews.size,
        reviews.firstOrNull()?.reviewedAt ?: Instant.EPOCH,
        reviews.lastOrNull()?.reviewedAt ?: Instant.EPOCH,
    )
}

/** 사용자 벡터 점수 (정해 둔 값). 마지막으로 뺀 상품과 비슷한 리뷰어를 들고 있다 */
private class FakeTaste : ReviewerTastePort {
    var scores: List<Pair<ProductId, Double>> = emptyList()
    var neighbors: List<Pair<String, Double>> = emptyList()
    var lastExclude: Set<ProductId> = emptySet()

    override fun topFor(model: ReviewerModel, reviewerId: String, limit: Int, exclude: Set<ProductId>): ReviewerScores {
        lastExclude = exclude
        return ReviewerScores(scores.filter { it.first !in exclude }.sortedByDescending { it.second }.take(limit), "m1")
    }

    override fun similarReviewers(model: ReviewerModel, reviewerId: String, limit: Int) = neighbors.take(limit)
}
