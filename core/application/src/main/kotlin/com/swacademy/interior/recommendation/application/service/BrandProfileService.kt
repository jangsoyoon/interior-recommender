package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.BrandProfileUseCase
import com.swacademy.interior.recommendation.application.port.out.BrandStatsPort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.BrandProfile
import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.PriceRange
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class BrandProfileService(
    private val stats: BrandStatsPort,
    private val products: ProductRepository,
) : BrandProfileUseCase {

    override fun profileOf(brand: String): BrandProfile? {
        val name = brand.trim().takeIf { it.isNotEmpty() && it.length <= 100 } ?: return null
        val s = stats.statsOf(name) ?: return null
        // 사진 있는 상품을 고르려고 조금 넉넉히 읽는다
        val featured = products.searchByKeyword(null, emptyList(), FEATURED_POOL, 0, PriceRange.ANY, CatalogSort.POPULAR, s.name)
            .sortedByDescending { it.imageUrl != null }
            .take(FEATURED)
        return BrandProfile(
            name = s.name,
            productCount = s.productCount,
            categories = s.categories,
            styles = s.styles,
            colors = s.colors,
            materials = s.materials,
            minPriceKrw = s.minPriceKrw,
            maxPriceKrw = s.maxPriceKrw,
            medianPriceKrw = s.medianPriceKrw,
            averageRating = s.averageRating,
            ratingCount = s.ratingCount,
            origin = BrandProfile.originOf(s.productCount, s.domesticCount),
            featured = featured,
        )
    }

    companion object {
        const val FEATURED = 4
        const val FEATURED_POOL = 12
    }
}
