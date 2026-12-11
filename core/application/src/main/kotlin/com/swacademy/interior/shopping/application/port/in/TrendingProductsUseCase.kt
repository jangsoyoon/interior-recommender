package com.swacademy.interior.shopping.application.port.`in`

import com.swacademy.interior.recommendation.domain.Product
import java.time.Duration
import java.time.Instant

/**
 * 첫 화면 "지금 많이 담는 상품": 최근 며칠 동안 회원들이 북마크·장바구니에 많이 담은 상품.
 * 담긴 기록이 모자라면 리뷰가 많은 상품으로 채운다 (서비스 초기에도 줄이 비지 않게)
 */
fun interface TrendingProductsUseCase {
    fun trending(query: TrendingQuery): List<TrendingProduct>
}

data class TrendingQuery(
    val limit: Int = 12,
    val window: Duration = Duration.ofDays(7),
    val now: Instant = Instant.now(),
) {
    init {
        require(limit in 1..40) { "limit은 1~40 사이여야 합니다" }
        require(!window.isNegative && !window.isZero && window <= Duration.ofDays(90)) { "기간은 1초~90일이어야 합니다" }
    }
}

/**
 * @param addedBy 기간 안에 담은 회원 수. 0 이면 담긴 기록이 없어 인기(리뷰) 순으로 채운 상품
 * @param change 바로 앞 같은 길이 기간의 순위와 비교 (실시간 검색어 순위처럼 ▲▼·NEW)
 */
class TrendingProduct(val product: Product, val addedBy: Int, val change: RankChange = RankChange.Same)

sealed interface RankChange {
    /** 지난 기간보다 n 계단 올랐다 (n > 0) / 내려갔다 (n < 0) */
    data class Moved(val steps: Int) : RankChange
    /** 지난 기간 순위에 없었다 */
    data object New : RankChange
    /** 같거나, 담긴 기록 없이 채운 상품이라 비교하지 않는다 */
    data object Same : RankChange
}
