package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.shopping.application.port.out.DemoReviewHidingPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component

/** 시연 회원이 지운 학습 데이터 리뷰 (hidden_reviewer_review). 같은 상품을 다시 지워도 한 줄 */
@Component
class JdbcDemoReviewHiding(
    private val jdbcTemplate: JdbcTemplate,
) : DemoReviewHidingPort {

    override fun isHidden(memberId: String, itemId: String): Boolean =
        jdbcTemplate.queryForObject(
            "select exists (select 1 from hidden_reviewer_review where member_id = ? and item_id = ?)",
            Boolean::class.java,
            memberId,
            itemId,
        ) == true

    override fun hide(memberId: String, itemId: String) {
        jdbcTemplate.update(
            "insert into hidden_reviewer_review (member_id, item_id, hidden_at) values (?, ?, now()) on conflict do nothing",
            memberId,
            itemId,
        )
    }
}
