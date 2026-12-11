package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.BrandProfileUseCase
import com.swacademy.interior.recommendation.application.port.out.BrandStats
import com.swacademy.interior.recommendation.application.service.BrandProfileService
import com.swacademy.interior.recommendation.domain.BrandOrigin
import com.swacademy.interior.recommendation.domain.TagCount
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** 브랜드 소개. UseCase 인터페이스 기준으로만 테스트한다. */
class BrandProfileUseCaseTest {

    private val products = FakeProductRepository()
    private val stats = mutableMapOf<String, BrandStats>()
    private val brands: BrandProfileUseCase = BrandProfileService({ stats[it.lowercase()] }, products)

    private fun stats(name: String, count: Int, domestic: Int) = BrandStats(
        name = name,
        productCount = count,
        domesticCount = domestic,
        categories = listOf(TagCount("Chairs", count)),
        styles = listOf(TagCount("Modern", 2)),
        colors = emptyList(),
        materials = emptyList(),
        minPriceKrw = 30_000,
        maxPriceKrw = 90_000,
        medianPriceKrw = 50_000,
        averageRating = 4.3,
        ratingCount = 120,
    )

    @Test
    fun `대표 상품은 그 브랜드의 인기 순이고 사진 있는 것이 먼저다`() {
        products.save(
            product("F1", CHAIRS, brand = "Furmax", reviewCount = 9),
            product("F2", TABLES, brand = "furmax", reviewCount = 5),
            product("O1", CHAIRS, brand = "Other", reviewCount = 99),
        )
        stats["furmax"] = stats("Furmax", 2, 0)

        val profile = brands.profileOf(" furmax ")!!

        assertThat(profile.name).isEqualTo("Furmax")
        assertThat(profile.featured.map { it.id.value }).containsExactly("F1", "F2")
        assertThat(profile.origin).isEqualTo(BrandOrigin.OVERSEAS)
    }

    @Test
    fun `조달청 상품만 있으면 국내 공급업체이고, 없는 브랜드는 null`() {
        stats["(주)우드메탈"] = stats("(주)우드메탈", 3, 3)

        assertThat(brands.profileOf("(주)우드메탈")!!.origin).isEqualTo(BrandOrigin.DOMESTIC_PUBLIC)
        assertThat(brands.profileOf("없는브랜드")).isNull()
        assertThat(brands.profileOf("  ")).isNull()
    }
}
