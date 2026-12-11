package com.swacademy.interior.recommendation.domain

/**
 * 브랜드 소개: 카탈로그에 있는 그 브랜드 상품들로 만든 프로필.
 * 실제 회사 이름이라 지어낸 이야기(창립 연도·철학 등)는 넣지 않고, 데이터에서 셀 수 있는 것만 담는다
 */
class BrandProfile(
    /** 카탈로그에서 가장 많이 쓰인 표기 (대소문자) */
    val name: String,
    val productCount: Int,
    /** 많이 파는 품목 (상품 수 순) */
    val categories: List<TagCount>,
    val styles: List<TagCount>,
    /** 큰 색상 (Brown 등) */
    val colors: List<TagCount>,
    val materials: List<TagCount>,
    val minPriceKrw: Int?,
    val maxPriceKrw: Int?,
    val medianPriceKrw: Int?,
    /** 평점 수 가중 평균 (평점이 하나도 없으면 null) */
    val averageRating: Double?,
    /** 평점·리뷰 수 합 (상품마다 둘 중 큰 값) */
    val ratingCount: Long,
    val origin: BrandOrigin,
    /** 대표 상품 (인기 순): 소개 사진으로 쓴다 */
    val featured: List<Product>,
) {
    init {
        require(name.isNotBlank()) { "브랜드 이름이 비어 있습니다" }
        require(productCount > 0) { "상품이 없는 브랜드는 소개할 수 없습니다" }
    }

    /** 대표 사진: 사진 있는 대표 상품 */
    fun coverImages(limit: Int = 4): List<String> = featured.mapNotNull { it.imageUrl }.take(limit)

    companion object {
        /** 조달청 나라장터 상품은 KR 로 시작한다 (interior-data/scripts/g2b_to_catalog.py) */
        fun originOf(productCount: Int, domesticCount: Int): BrandOrigin = when {
            domesticCount <= 0 -> BrandOrigin.OVERSEAS
            domesticCount >= productCount -> BrandOrigin.DOMESTIC_PUBLIC
            else -> BrandOrigin.MIXED
        }

        const val DOMESTIC_PREFIX = "KR"
    }
}

data class TagCount(val name: String, val count: Int)

enum class BrandOrigin {
    /** 조달청 나라장터 종합쇼핑몰 등록 국내 공급업체 */
    DOMESTIC_PUBLIC,
    /** 아마존 리뷰 데이터의 해외 판매 상품 */
    OVERSEAS,
    MIXED,
}
