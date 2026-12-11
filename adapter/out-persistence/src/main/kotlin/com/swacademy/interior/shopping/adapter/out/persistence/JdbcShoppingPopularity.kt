package com.swacademy.interior.shopping.adapter.out.persistence

import com.swacademy.interior.shopping.application.port.out.ShoppingPopularityPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.sql.Timestamp
import java.time.Instant

/**
 * 북마크(bookmark.saved_at)·장바구니(cart_line.added_at)를 합쳐, 기간 안에 담은 회원 수로 센다.
 * 북마크 (회원, 상품) 은 유일하고, 장바구니도 회원마다 같은 상품은 한 줄이라 (회원, 상품) 으로 묶으면 한 사람이 한 번이다
 */
@Component
class JdbcShoppingPopularity(
    private val jdbcTemplate: JdbcTemplate,
) : ShoppingPopularityPort {

    override fun mostAdded(from: Instant, to: Instant, limit: Int): List<Pair<String, Int>> {
        val a = Timestamp.from(from)
        val b = Timestamp.from(to)
        return jdbcTemplate.query(SQL, { rs, _ -> rs.getString("item_id") to rs.getInt("members") }, a, b, a, b, limit)
    }

    companion object {
        private val SQL = """
            select item_id, count(distinct member_id) as members, max(added_at) as last_added
            from (
                select member_id, item_id, saved_at as added_at from bookmark where saved_at >= ? and saved_at < ?
                union all
                select member_id, item_id, added_at from cart_line where added_at >= ? and added_at < ?
            ) added
            group by item_id
            order by members desc, last_added desc, item_id
            limit ?
        """.trimIndent()
    }
}
