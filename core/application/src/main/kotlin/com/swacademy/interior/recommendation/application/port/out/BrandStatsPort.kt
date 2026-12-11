package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.TagCount

/** 브랜드 상품들의 집계 (브랜드 이름은 대소문자를 가리지 않는다). 상품이 없으면 null */
fun interface BrandStatsPort {
    fun statsOf(brand: String): BrandStats?
}

class BrandStats(
    val name: String,
    val productCount: Int,
    /** 조달청 나라장터(국내) 상품 수 */
    val domesticCount: Int,
    val categories: List<TagCount>,
    val styles: List<TagCount>,
    val colors: List<TagCount>,
    val materials: List<TagCount>,
    val minPriceKrw: Int?,
    val maxPriceKrw: Int?,
    val medianPriceKrw: Int?,
    val averageRating: Double?,
    val ratingCount: Long,
)
