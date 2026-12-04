package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.application.port.out.InteractionEventRepository
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.InteractionType
import com.swacademy.interior.recommendation.domain.ProductId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Instant
import java.util.UUID

/** 행동 기록을 실제 PostgreSQL에 쌓고, 같은 eventId는 한 번만 저장되는지 확인한다. */
@SpringBootTest(classes = [CatalogPersistenceIntegrationTest.TestApplication::class])
class InteractionEventPersistenceIntegrationTest {

    @Autowired lateinit var repository: InteractionEventRepository
    @Autowired lateinit var jdbc: JdbcTemplate

    private fun event(id: String, context: Map<String, String> = emptyMap()) = InteractionEvent(
        eventId = id, type = InteractionType.CLICK, occurredAt = Instant.now(), userId = "u_1", sessionId = "s_1",
        recommendationId = "r_1", itemId = ProductId("C1"), anchorItemId = null, position = 2,
        surface = "Chairs", modelVersion = "rules-20261201", context = context,
    )

    @Test
    fun `같은 eventId는 한 번만 저장한다`() {
        val id = UUID.randomUUID().toString()

        val first = repository.appendAll(listOf(event(id, mapOf("roomApplied" to "true", "note" to "say \"hi\""))))
        val again = repository.appendAll(listOf(event(id)))

        assertThat(first).isEqualTo(1)
        assertThat(again).isZero()
        val row = jdbc.queryForMap("select event_type, context->>'note' as note, anchor_item_id from interaction_event where event_id = ?", id)
        assertThat(row["event_type"]).isEqualTo("click")
        assertThat(row["note"]).isEqualTo("say \"hi\"")
        assertThat(row["anchor_item_id"]).isNull()
    }

    @Test
    fun `기간으로 읽으면 context까지 그대로 돌려받는다`() {
        val id = UUID.randomUUID().toString()
        val at = Instant.parse("2026-11-15T03:00:00Z")
        repository.appendAll(listOf(event(id, mapOf("roomApplied" to "true", "analysisId" to "room-1")).copy(occurredAt = at)))

        val found = repository.findOccurredBetween(Instant.parse("2026-11-15T00:00:00Z"), Instant.parse("2026-11-16T00:00:00Z"))
            .single { it.eventId == id }

        assertThat(found.occurredAt).isEqualTo(at)
        assertThat(found.context).containsEntry("analysisId", "room-1").containsEntry("roomApplied", "true")
        assertThat(found.position).isEqualTo(2)
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { "jdbc:tc:postgresql:16-alpine:///interior" }
        }
    }
}
