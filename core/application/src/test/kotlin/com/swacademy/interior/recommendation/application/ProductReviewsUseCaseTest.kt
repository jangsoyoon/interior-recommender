package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.ProductReviewsQuery
import com.swacademy.interior.recommendation.application.port.`in`.ProductReviewsUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductReviewQueryPort
import com.swacademy.interior.recommendation.application.service.ProductReviewsService
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductReview
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.ReviewSort
import com.swacademy.interior.recommendation.domain.ReviewSummary
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Instant

/** 상품 상세 리뷰. UseCase 인터페이스 기준으로만 테스트한다. */
class ProductReviewsUseCaseTest {

    private val products = FakeProductRepository().apply { save(product("T1", TABLES)) }
    private val port = object : ProductReviewQueryPort {
        var summaries = 0
        override fun summaryOf(itemId: ProductId): ReviewSummary {
            summaries++
            return ReviewSummary(2, 4.5, mapOf(5 to 1, 4 to 1))
        }
        override fun page(itemId: ProductId, sort: ReviewSort, limit: Int, offset: Int) =
            listOf(ProductReview(itemId, "AFSKPY37N3C", 5.0, "Love", "Great", Instant.EPOCH)).drop(offset).take(limit)
    }
    private val useCase: ProductReviewsUseCase = ProductReviewsService(products, port)

    @Test
    fun `첫 쪽은 요약과 목록, 더 보기 쪽은 목록만`() {
        val first = useCase.reviews(ProductReviewsQuery(ProductId("T1")))
        val next = useCase.reviews(ProductReviewsQuery(ProductId("T1"), offset = 10))

        assertThat(first.summary!!.count).isEqualTo(2)
        assertThat(first.items.single().maskedReviewer()).isEqualTo("AFSK****")
        assertThat(next.summary).isNull()
        assertThat(port.summaries).isEqualTo(1)
    }

    @Test
    fun `없는 상품이면 ProductNotFound, 정렬 이름은 모르면 최신순`() {
        assertThatThrownBy { useCase.reviews(ProductReviewsQuery(ProductId("NOPE"))) }
            .isInstanceOf(RecommendationException.ProductNotFound::class.java)
        assertThat(ReviewSort.of("rating-high")).isEqualTo(ReviewSort.RATING_HIGH)
        assertThat(ReviewSort.of(null)).isEqualTo(ReviewSort.RECENT)
    }
}
