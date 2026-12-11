package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.shopping.adapter.out.persistence.JdbcShoppingPopularity
import com.swacademy.interior.shopping.application.port.out.BookmarkRepository
import com.swacademy.interior.shopping.application.port.out.CartRepository
import com.swacademy.interior.shopping.domain.Bookmark
import com.swacademy.interior.shopping.domain.Cart
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

/** 지금 많이 담는 상품 집계 (북마크 + 장바구니, 한 회원은 한 번) 를 실제 PostgreSQL에서 확인한다 */
@SpringBootTest(classes = [CatalogPersistenceIntegrationTest.TestApplication::class])
class ShoppingPopularityIntegrationTest {

    @Autowired lateinit var members: MemberRepository
    @Autowired lateinit var bookmarks: BookmarkRepository
    @Autowired lateinit var carts: CartRepository
    @Autowired lateinit var jdbc: JdbcTemplate
    @Autowired lateinit var tx: TransactionTemplate

    private fun member() = members.save(Member.joinWithEmail("담기" + UUID.randomUUID().toString().take(8))).id

    @Test
    fun `기간 안에 담은 회원 수 순이고, 북마크와 장바구니에 같이 담아도 한 번으로 센다`() {
        val tag = UUID.randomUUID().toString().take(6).uppercase()
        val hot = "HOT$tag"
        val warm = "WARM$tag"
        val old = "OLD$tag"
        val since = Instant.parse("2026-12-01T00:00:00Z")
        val recent = since.plusSeconds(3600)

        val a = member()
        val b = member()
        bookmarks.save(Bookmark.of(a, hot, recent))
        bookmarks.save(Bookmark.of(b, hot, recent))
        bookmarks.save(Bookmark.of(a, warm, recent))
        bookmarks.save(Bookmark.of(a, old, since.minusSeconds(60)))      // 기간 앞
        bookmarks.save(Bookmark.of(b, old, since.plusSeconds(90_000)))   // 기간 뒤
        tx.executeWithoutResult {
            val cart = carts.save(Cart.of(a))
            cart.add(hot, at = recent)                                    // a 는 hot 을 이미 북마크했다 → 한 번
        }

        val result = JdbcShoppingPopularity(jdbc).mostAdded(since, since.plusSeconds(86_400), 100).filter { it.first.endsWith(tag) }

        assertThat(result).containsExactly(hot to 2, warm to 1)
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { "jdbc:tc:postgresql:16-alpine:///interior" }
        }
    }
}
