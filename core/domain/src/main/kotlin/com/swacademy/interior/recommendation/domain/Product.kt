package com.swacademy.interior.recommendation.domain

@JvmInline
value class ProductId(val value: String)

@JvmInline
value class Category(val name: String)

/**
 * 추천 대상 상품.
 * 카탈로그는 파이썬 파이프라인 결과를 적재해서 읽기만 하므로 JDBC로 매핑한다.
 */
class Product(
    val id: ProductId,
    val name: String,
    val category: Category,
    val attributes: ProductAttributes,
    val reviewCount: Int,
    val imageUrl: String? = null,
    /** 품목 묶음 (dining_furniture, table_linens, bedding ...). 공간을 얼마나 반영할지 정하는 데 쓴다 */
    val scope: String? = null,
    /** 아마존 상품 페이지의 전체 평점 수 (본문 없는 평점 포함). 모르면 0 */
    val ratingCount: Int = 0,
    /** 누구를 위한 상품인지 (어른·아이·아기). 모르면 어른용 */
    val audience: Audience = Audience.ADULT,
    /** 판매가 (시연용 원화). 모르면 null */
    val price: Price? = null,
) {
    /**
     * 사람들이 얼마나 사서 써 봤는지. 아마존 평점 수와 우리 데이터의 리뷰 수 중 큰 값.
     * 리뷰 수는 본문 있는 리뷰를 중복 제거하고 남긴 것이라 인기를 크게 줄여 보인다
     * (예: 리뷰 1개인데 아마존 평점은 407개인 이불 커버가 숨은 상품으로 표시됐다)
     */
    fun popularity(): Int = maxOf(ratingCount, reviewCount)

    fun belongsTo(category: Category): Boolean = this.category == category

    /**
     * 같은 가격대인지. 가격대는 품목 안에서 4등분한 값이라, 품목이 달라도 "그 품목에서 비슷한 급"이라는 뜻이다
     * (상위 25% 침대 → 협탁도 협탁 중 상위 25%). 어느 한쪽이라도 가격을 모르면 false
     */
    fun isInSamePriceTierAs(other: Product): Boolean = attributes.priceDistanceTo(other.attributes) == 0

    /** 이름에 검색어가 들어 있는지 (대소문자 무시) */
    fun matchesKeyword(keyword: String): Boolean = name.contains(keyword, ignoreCase = true)

    override fun equals(other: Any?): Boolean = other is Product && other.id == id
    override fun hashCode(): Int = id.hashCode()
}

/**
 * 판매가 (원). 시연용: 아마존 원본 가격을 고정 환율로 바꾼 값이고,
 * 원본 가격이 없는 상품은 같은 품목 중앙값으로 정한 예상가(estimated)다
 */
data class Price(val krw: Int, val estimated: Boolean = false) {
    init {
        require(krw > 0) { "가격은 0보다 커야 합니다" }
    }

    operator fun times(quantity: Int): Long = krw.toLong() * quantity
}
