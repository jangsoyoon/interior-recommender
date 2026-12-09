package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.data.domain.Limit
import java.time.Instant
import java.util.UUID

/** 보드와 핀(@ElementCollection + 순서 칼럼)을 실제 PostgreSQL에서 확인한다. */
@SpringBootTest(classes = [CatalogPersistenceIntegrationTest.TestApplication::class])
class BoardPersistenceIntegrationTest {

    @Autowired lateinit var boards: BoardRepository
    @Autowired lateinit var members: MemberRepository
    @Autowired lateinit var analyses: RoomAnalysisRepository
    @Autowired lateinit var tx: TransactionTemplate
    @Autowired lateinit var jdbc: JdbcTemplate

    private fun member(): String = members.save(Member.join(AuthProvider.KAKAO, "보드주인" + UUID.randomUUID().toString().take(8))).id

    private fun pinsOf(boardId: String): List<String> =
        tx.execute { boards.findById(boardId)!!.pins().map { it.itemId } }!!

    @Test
    fun `담은 순서와 공개 여부가 저장된다`() {
        val id = boards.save(Board.create(member(), BoardKind.HOME, "침실")).id

        tx.executeWithoutResult {
            val board = boards.findById(id)!!
            board.pin("B1", analysisId = "room-1")
            board.pin("B2")
            board.pin("B3")
            board.publish()
        }

        assertThat(pinsOf(id)).containsExactly("B1", "B2", "B3")
        val saved = tx.execute { boards.findById(id)!!.let { it.visibility to it.pins().first().analysisId } }!!
        assertThat(saved.first).isEqualTo(Visibility.PUBLIC)
        assertThat(saved.second).isEqualTo("room-1")
    }

    @Test
    fun `중간 상품을 빼도 나머지 순서가 유지된다`() {
        val id = boards.save(Board.create(member(), BoardKind.HOME, "침실")).id
        tx.executeWithoutResult { boards.findById(id)!!.apply { pin("B1"); pin("B2"); pin("B3") } }

        tx.executeWithoutResult { boards.findById(id)!!.unpin("B2") }

        assertThat(pinsOf(id)).containsExactly("B1", "B3")
    }

    @Test
    fun `내 보드는 최근에 만든 순으로 찾고, 삭제하면 핀도 같이 지워진다`() {
        val owner = member()
        val first = boards.save(Board.create(owner, BoardKind.HOME, "다이닝", at = java.time.Instant.parse("2026-11-01T00:00:00Z")))
        val second = boards.save(Board.create(owner, BoardKind.INSPIRATION, "추구미", at = java.time.Instant.parse("2026-11-02T00:00:00Z")))
        tx.executeWithoutResult { boards.findById(second.id)!!.pin("B1") }

        assertThat(boards.findByOwnerIdOrderByCreatedAtDesc(owner).map { it.id }).containsExactly(second.id, first.id)

        tx.executeWithoutResult { boards.delete(boards.findById(second.id)!!) }
        assertThat(boards.findById(second.id)).isNull()
        assertThat(jdbc.queryForObject("select count(*) from board_pin where board_id = ?", Int::class.java, second.id)).isZero()
    }

    @Test
    fun `추구미 사진은 올린 순서대로 저장되고, 보드를 지우면 연결도 지워진다`() {
        val id = boards.save(Board.create(member(), BoardKind.INSPIRATION, "추구미")).id
        val photoIds = (1..3).map {
            val analysisId = RoomAnalysis.newId()
            analyses.save(RoomAnalysis.request(analysisId, "/photos/$analysisId/room.jpg", null)).id
        }

        tx.executeWithoutResult { boards.findById(id)!!.apply { photoIds.forEach { addPhoto(it) } } }
        tx.executeWithoutResult { boards.findById(id)!!.removePhoto(photoIds[1]) }

        val saved = tx.execute { boards.findById(id)!!.photos().map { it.analysisId } }!!
        assertThat(saved).containsExactly(photoIds[0], photoIds[2])

        tx.executeWithoutResult { boards.delete(boards.findById(id)!!) }
        assertThat(jdbc.queryForObject("select count(*) from board_photo where board_id = ?", Int::class.java, id)).isZero()
    }

    /** 사진 빼기·보드 지우기와 분석 지우기를 한 트랜잭션에서 해도 외래 키(board_photo → room_analysis)에 걸리지 않는다 */
    @Test
    fun `사진을 빼거나 보드를 지우면서 같은 트랜잭션에서 분석을 지울 수 있다`() {
        val id = boards.save(Board.create(member(), BoardKind.INSPIRATION, "추구미")).id
        val (a1, a2) = (1..2).map {
            val analysisId = RoomAnalysis.newId()
            analyses.save(RoomAnalysis.request(analysisId, "/photos/$analysisId/room.jpg", null)).id
        }
        tx.executeWithoutResult { boards.findById(id)!!.apply { addPhoto(a1); addPhoto(a2) } }

        tx.executeWithoutResult {
            boards.findById(id)!!.removePhoto(a1)
            analyses.delete(analyses.findById(a1)!!)
        }
        assertThat(analyses.findById(a1)).isNull()

        tx.executeWithoutResult {
            boards.delete(boards.findById(id)!!)
            analyses.delete(analyses.findById(a2)!!)
        }
        assertThat(analyses.findById(a2)).isNull()
        assertThat(boards.findById(id)).isNull()
    }

    @Test
    fun `공개 보드만 최근에 만든 순으로 limit 개까지 읽는다`() {
        val owner = member()
        val base = Instant.parse("2026-12-07T00:00:00Z")
        val old = Board.create(owner, BoardKind.HOME, "예전 공개", base).apply { publish() }
        val hidden = Board.create(owner, BoardKind.HOME, "비공개", base.plusSeconds(10))
        val mid = Board.create(owner, BoardKind.INSPIRATION, "중간 공개", base.plusSeconds(20)).apply { publish() }
        val recent = Board.create(owner, BoardKind.HOME, "최근 공개", base.plusSeconds(30)).apply { publish() }
        listOf(old, hidden, mid, recent).forEach { boards.save(it) }

        val found = tx.execute { boards.findByVisibilityOrderByCreatedAtDesc(Visibility.PUBLIC, Limit.of(500)).map { it.id } }!!
            .filter { it in setOf(old.id, hidden.id, mid.id, recent.id) }
        val top = tx.execute { boards.findByVisibilityOrderByCreatedAtDesc(Visibility.PUBLIC, Limit.of(1)) }!!

        assertThat(found).containsExactly(recent.id, mid.id, old.id)
        assertThat(top).hasSize(1)
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { "jdbc:tc:postgresql:16-alpine:///interior" }
        }
    }
}
