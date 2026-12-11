package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.application.port.out.ReviewerAccountRepository
import com.swacademy.interior.recommendation.domain.ReviewerAccount
import com.swacademy.interior.recommendation.domain.ReviewerKey
import com.swacademy.interior.recommendation.domain.ReviewerModel
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.sql.Timestamp

/** 회원 ↔ 학습 모델 사용자 연결. 추천 쪽 저장소라 JPA 가 아니라 JDBC 로 둔다 (ProductRepository 와 같은 이유) */
@org.springframework.stereotype.Repository
class JdbcReviewerAccountRepository(
    private val jdbcTemplate: JdbcTemplate,
) : ReviewerAccountRepository {

    override fun save(account: ReviewerAccount): ReviewerAccount {
        jdbcTemplate.update(
            UPSERT,
            account.memberId,
            account.reviewer.model.name,
            account.reviewer.reviewerId,
            Timestamp.from(account.linkedAt),
        )
        return account
    }

    override fun findByMemberId(memberId: String): ReviewerAccount? =
        jdbcTemplate.query("$SELECT where member_id = ?", MAPPER, memberId).firstOrNull()

    override fun findByReviewer(reviewer: ReviewerKey): ReviewerAccount? =
        jdbcTemplate.query("$SELECT where model = ? and reviewer_id = ?", MAPPER, reviewer.model.name, reviewer.reviewerId).firstOrNull()

    companion object {
        private const val SELECT = "select member_id, model, reviewer_id, linked_at from reviewer_account"

        private const val UPSERT = """
            insert into reviewer_account (member_id, model, reviewer_id, linked_at) values (?, ?, ?, ?)
            on conflict (member_id) do update
               set model = excluded.model, reviewer_id = excluded.reviewer_id, linked_at = excluded.linked_at
        """

        private val MAPPER = RowMapper { rs, _ ->
            ReviewerAccount.restore(
                memberId = rs.getString("member_id"),
                reviewer = ReviewerKey(ReviewerModel.valueOf(rs.getString("model")), rs.getString("reviewer_id")),
                linkedAt = rs.getTimestamp("linked_at").toInstant(),
            )
        }
    }
}
