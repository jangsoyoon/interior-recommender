package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.ProductDescriptionUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductDescriptionRepository
import com.swacademy.interior.recommendation.application.service.ProductDescriptionService
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductDescriptionHit
import com.swacademy.interior.recommendation.domain.ProductId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 설명 글 검색. UseCase 인터페이스 기준으로만 테스트한다. */
class ProductDescriptionUseCaseTest {

    private val products = FakeProductRepository().apply { save(product("A", TABLES), product("B", TABLES)) }
    private val bodies = mapOf("A" to "Sturdy table that resists pet scratches.", "B" to "Glass top table.", "GONE" to "removed pet bed")
    private val reviews = mapOf("A" to "★5 \"My cats scratch it daily and it still looks new.\"", "B" to "")
    private val descriptions: ProductDescriptionUseCase = ProductDescriptionService(products, object : ProductDescriptionRepository {
        override fun findBody(id: ProductId): String? = bodies[id.value]
        override fun findReviews(id: ProductId): String? = reviews[id.value]
        override fun search(query: String, categories: Set<Category>, limit: Int): List<ProductDescriptionHit> =
            bodies.filterValues { query.split(" ").any { w -> it.contains(w, ignoreCase = true) } }
                .map { (id, body) -> ProductDescriptionHit(ProductId(id), body, 1.0, reviews[id]?.takeIf { r -> query.split(" ").any { w -> r.contains(w, ignoreCase = true) } }) }
                .take(limit)
    })

    @Test
    fun `설명 글에서 찾은 상품을 근거 문장과 함께 주고, 카탈로그에서 빠진 상품은 뺀다`() {
        val found = descriptions.search("pet scratch")

        assertThat(found.map { it.product.id.value }).containsExactly("A")
        assertThat(found.single().snippet).contains("pet scratches")
        assertThat(found.single().reviewEvidence).contains("cats scratch")
        assertThat(descriptions.description(ProductId("A"))).startsWith("Sturdy")
    }

    @Test
    fun `리뷰 문장은 있을 때만 준다`() {
        assertThat(descriptions.reviews(ProductId("A"))).startsWith("★5")
        assertThat(descriptions.reviews(ProductId("B"))).isNull()
        assertThat(descriptions.reviews(ProductId("NONE"))).isNull()
    }

    @Test
    fun `너무 짧은 검색어는 거절한다`() {
        assertThatThrownBy { descriptions.search(" ") }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
