package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.application.port.out.InteractionEventRepository
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.InteractionType
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowCallbackHandler
import org.springframework.jdbc.core.RowMapper
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant

/**
 * 행동 기록을 추가만 한다. 같은 eventId는 무시한다(on conflict do nothing).
 * 팀 공통 약속 ③ 형식으로 내보내기 쉽게 칼럼 이름을 그 형식에 맞췄다.
 */
@org.springframework.stereotype.Repository
class JdbcInteractionEventRepository(
    private val jdbcTemplate: JdbcTemplate,
) : InteractionEventRepository {

    override fun appendAll(events: List<InteractionEvent>): Int {
        if (events.isEmpty()) return 0
        val results = jdbcTemplate.batchUpdate(INSERT, events, events.size) { ps, e ->
            ps.setString(1, e.eventId)
            ps.setString(2, e.type.name.lowercase())
            ps.setTimestamp(3, Timestamp.from(e.occurredAt))
            ps.setString(4, DOMAIN)
            ps.setString(5, e.userId)
            ps.setString(6, e.sessionId)
            ps.setString(7, e.recommendationId)
            ps.setString(8, e.itemId.value)
            e.anchorItemId?.let { ps.setString(9, it.value) } ?: ps.setNull(9, Types.VARCHAR)
            ps.setInt(10, e.position)
            ps.setString(11, e.surface)
            ps.setString(12, e.modelVersion)
            ps.setString(13, toJson(e.context))
        }
        return results.sumOf { batch -> batch.count { it > 0 } }
    }

    override fun findOccurredBetween(from: Instant, to: Instant): List<InteractionEvent> {
        val range = arrayOf<Any>(Timestamp.from(from), Timestamp.from(to))
        // context(jsonb)는 키·값 쌍으로 따로 읽어서 붙인다 (JSON 라이브러리 없이)
        val contexts = mutableMapOf<String, MutableMap<String, String>>()
        jdbcTemplate.query(SELECT_CONTEXT, RowCallbackHandler { rs ->
            contexts.getOrPut(rs.getString("event_id")) { linkedMapOf() }[rs.getString("key")] = rs.getString("value")
        }, *range)
        return jdbcTemplate.query(SELECT_EVENTS, RowMapper { rs, _ ->
            val id = rs.getString("event_id")
            InteractionEvent(
                eventId = id,
                type = InteractionType.valueOf(rs.getString("event_type").uppercase()),
                occurredAt = rs.getTimestamp("occurred_at").toInstant(),
                userId = rs.getString("user_id"),
                sessionId = rs.getString("session_id"),
                recommendationId = rs.getString("recommendation_id"),
                itemId = ProductId(rs.getString("item_id")),
                anchorItemId = rs.getString("anchor_item_id")?.let(::ProductId),
                position = rs.getInt("position"),
                surface = rs.getString("surface"),
                modelVersion = rs.getString("model_version"),
                context = contexts[id].orEmpty(),
            )
        }, *range)
    }

    /** context는 문자열 키·값만 받으므로 직접 JSON으로 만든다 */
    private fun toJson(context: Map<String, String>): String =
        context.entries.joinToString(",", "{", "}") { (k, v) -> "\"${escape(k)}\":\"${escape(v)}\"" }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    companion object {
        private const val DOMAIN = "interior"
        private val INSERT = """
            insert into interaction_event (event_id, event_type, occurred_at, domain, user_id, session_id,
                                           recommendation_id, item_id, anchor_item_id, position, surface,
                                           model_version, context)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
            on conflict (event_id) do nothing
        """.trimIndent()
        private val SELECT_EVENTS = """
            select event_id, event_type, occurred_at, user_id, session_id, recommendation_id, item_id,
                   anchor_item_id, position, surface, model_version
            from interaction_event
            where occurred_at >= ? and occurred_at < ?
            order by occurred_at, event_id
        """.trimIndent()
        private val SELECT_CONTEXT = """
            select e.event_id, c.key, c.value
            from interaction_event e, jsonb_each_text(e.context) c
            where e.occurred_at >= ? and e.occurred_at < ?
        """.trimIndent()
    }
}
