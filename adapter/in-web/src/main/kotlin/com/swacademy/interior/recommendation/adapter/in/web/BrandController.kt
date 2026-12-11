package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.recommendation.application.port.`in`.BrandProfileUseCase
import com.swacademy.interior.recommendation.domain.BrandProfile
import com.swacademy.interior.recommendation.domain.TagCount
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 브랜드 소개 (브랜드 페이지 머리)
 *  GET /api/v1/brands/{name}/profile   카탈로그에 없는 브랜드면 404
 */
@RestController
@RequestMapping("/api/v1/brands")
class BrandController(
    private val brands: BrandProfileUseCase,
) {
    @GetMapping("/{name}/profile")
    fun profile(@PathVariable name: String): ResponseEntity<BrandProfileResponse> =
        brands.profileOf(name)?.let { ResponseEntity.ok(it.toResponse()) } ?: ResponseEntity.notFound().build()
}

data class BrandProfileResponse(
    val name: String,
    val productCount: Int,
    val categories: List<TagCount>,
    val styles: List<TagCount>,
    val colors: List<TagCount>,
    val materials: List<TagCount>,
    val minPriceKrw: Int?,
    val maxPriceKrw: Int?,
    val medianPriceKrw: Int?,
    val averageRating: Double?,
    val ratingCount: Long,
    /** DOMESTIC_PUBLIC(조달청 나라장터) · OVERSEAS(아마존) · MIXED */
    val origin: String,
    val coverImages: List<String>,
    val featured: List<ProductSummaryResponse>,
)

private fun BrandProfile.toResponse() = BrandProfileResponse(
    name = name,
    productCount = productCount,
    categories = categories,
    styles = styles,
    colors = colors,
    materials = materials,
    minPriceKrw = minPriceKrw,
    maxPriceKrw = maxPriceKrw,
    medianPriceKrw = medianPriceKrw,
    averageRating = averageRating,
    ratingCount = ratingCount,
    origin = origin.name,
    coverImages = coverImages(),
    featured = featured.map { it.toSummary() },
)
