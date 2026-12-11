package com.swacademy.interior.shopping

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.shopping.application.port.`in`.RankChange
import com.swacademy.interior.shopping.application.port.`in`.TrendingProductsUseCase
import com.swacademy.interior.shopping.application.port.`in`.TrendingQuery
import com.swacademy.interior.shopping.application.port.out.ShoppingPopularityPort
import com.swacademy.interior.shopping.application.service.TrendingProductsService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** 지금 많이 담는 상품. UseCase 인터페이스 기준으로만 테스트한다. */
class TrendingProductsUseCaseTest {

    private val products = FakeProductRepository().apply {
        save(
            product("T1", TABLES, reviewCount = 50),
            product("T2", TABLES, reviewCount = 10),
            product("C1", CHAIRS, reviewCount = 30),
            product("C2", CHAIRS, reviewCount = 1),
        )
    }
    private val popularity = FakePopularity()
    private val useCase: TrendingProductsUseCase = TrendingProductsService(popularity, products)
    private val now = Instant.parse("2026-12-11T00:00:00Z")

    @Test
    fun `기간 안에 많이 담긴 순서대로, 카탈로그에 없는 상품은 건너뛴다`() {
        popularity.counts = listOf("C2" to 5, "GONE" to 4, "T2" to 3)

        val result = useCase.trending(TrendingQuery(limit = 2, now = now))

        assertThat(result.map { it.product.id.value }).containsExactly("C2", "T2")
        assertThat(result.map { it.addedBy }).containsExactly(5, 3)
        assertThat(popularity.lastSince).isEqualTo(now.minus(Duration.ofDays(7)))
    }

    @Test
    fun `담긴 기록이 모자라면 리뷰가 많은 상품으로 겹치지 않게 채운다`() {
        popularity.counts = listOf("C1" to 2)

        val result = useCase.trending(TrendingQuery(limit = 3, now = now))

        assertThat(result.map { it.product.id.value }).containsExactly("C1", "T1", "T2")
        assertThat(result.map { it.addedBy }).containsExactly(2, 0, 0)
    }

    @Test
    fun `지난 기간 순위와 비교해 오르내림과 새로 들어온 상품을 알려 준다`() {
        popularity.previous = listOf("T2" to 4, "C2" to 3, "C1" to 1)
        popularity.counts = listOf("C2" to 5, "T2" to 3, "T1" to 2, "C1" to 1)

        val result = useCase.trending(TrendingQuery(limit = 4, now = now))

        assertThat(result.map { it.change }).containsExactly(
            RankChange.Moved(1),   // C2 2위 → 1위
            RankChange.Moved(-1),  // T2 1위 → 2위
            RankChange.New,        // T1 지난 기간에 없음
            RankChange.Moved(-1),  // C1 3위 → 4위
        )
    }

    @Test
    fun `개수와 기간은 정해진 범위만`() {
        assertThatThrownBy { TrendingQuery(limit = 0) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { TrendingQuery(window = Duration.ofDays(91)) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}

private class FakePopularity : ShoppingPopularityPort {
    /** 이번 기간 */
    var counts: List<Pair<String, Int>> = emptyList()
    /** 바로 앞 기간 */
    var previous: List<Pair<String, Int>> = emptyList()
    var lastSince: Instant? = null
    override fun mostAdded(from: Instant, to: Instant, limit: Int): List<Pair<String, Int>> {
        val current = lastSince == null || from >= lastSince!!
        if (current) lastSince = from
        return (if (current) counts else previous).take(limit)
    }
}
