package com.swacademy.interior.recommendation.domain

/**
 * 상품 목록 정렬. RECOMMENDED 는 회원 취향(학습 모델)으로 매기므로 저장소가 아니라 서비스가 정렬한다.
 * 비로그인·취향이 없는 회원의 추천순은 인기순과 같다
 */
enum class CatalogSort {
    RECOMMENDED, POPULAR, PRICE_ASC, PRICE_DESC;

    companion object {
        fun of(value: String?): CatalogSort =
            entries.firstOrNull { it.name.equals(value?.trim()?.replace('-', '_'), ignoreCase = true) } ?: RECOMMENDED
    }
}

/** 가격대 (원, 양 끝 포함). 둘 다 없으면 모든 가격. 경계를 하나라도 두면 가격이 없는 상품은 빠진다 */
data class PriceRange(val min: Long? = null, val max: Long? = null) {
    init {
        require(min == null || min >= 0) { "최소 가격은 0 이상이어야 합니다" }
        require(max == null || max >= 0) { "최대 가격은 0 이상이어야 합니다" }
        require(min == null || max == null || min <= max) { "최소 가격이 최대 가격보다 클 수 없습니다" }
    }

    fun isAny(): Boolean = min == null && max == null

    fun contains(krw: Long?): Boolean =
        isAny() || (krw != null && (min == null || krw >= min) && (max == null || krw <= max))

    companion object {
        val ANY = PriceRange()
    }
}
