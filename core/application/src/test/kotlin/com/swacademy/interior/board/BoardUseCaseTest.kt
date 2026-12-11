package com.swacademy.interior.board

import com.swacademy.interior.analysis.application.port.`in`.DiscardRoomAnalysisUseCase
import com.swacademy.interior.board.application.port.`in`.CreateBoardCommand
import com.swacademy.interior.board.application.port.`in`.ManageBoardUseCase
import com.swacademy.interior.board.application.port.`in`.PinCommand
import com.swacademy.interior.board.application.port.`in`.PinProductUseCase
import com.swacademy.interior.board.application.port.`in`.ViewBoardUseCase
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.application.service.BoardService
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.product
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.springframework.data.domain.Limit
import org.junit.jupiter.api.Test

/** 보드 UseCase. 인터페이스 기준으로만 테스트한다. */
class BoardUseCaseTest {

    private val boards = FakeBoardRepository()
    private val products = FakeProductRepository().apply {
        save(product("C1", CHAIRS), product("C2", CHAIRS), product("C3", CHAIRS))
    }
    private val service = BoardService(boards, products, DiscardRoomAnalysisUseCase { })  // 우리 집 보드는 사진이 없다
    private val manage: ManageBoardUseCase = service
    private val pins: PinProductUseCase = service
    private val view: ViewBoardUseCase = service

    private val me = "member-me"
    private val other = "member-other"

    private fun myBoard(title: String = "침실") = manage.create(CreateBoardCommand(me, BoardKind.HOME, title))

    @Test
    fun `새 보드는 비공개로 만들어진다`() {
        assertThat(myBoard().visibility).isEqualTo(Visibility.PRIVATE)
    }

    @Test
    fun `담은 순서대로 상품을 보여 주고, 같은 상품은 한 번만 담긴다`() {
        val board = myBoard()

        assertThat(pins.pin(PinCommand(me, board.id, "C2"))).isTrue()
        assertThat(pins.pin(PinCommand(me, board.id, "C1", analysisId = "room-1"))).isTrue()
        assertThat(pins.pin(PinCommand(me, board.id, "C2"))).isFalse()

        val shown = view.board(board.id, me)
        assertThat(shown.products.map { it.id.value }).containsExactly("C2", "C1")
        assertThat(shown.editable).isTrue()
    }

    @Test
    fun `카탈로그에 없는 상품은 담을 수 없다`() {
        val board = myBoard()

        assertThatThrownBy { pins.pin(PinCommand(me, board.id, "NOPE")) }
            .isInstanceOf(BoardException.ProductNotFound::class.java)
    }

    @Test
    fun `남의 비공개 보드는 없는 것처럼 보인다`() {
        val board = myBoard()

        assertThatThrownBy { view.board(board.id, other) }.isInstanceOf(BoardException.NotFound::class.java)
        assertThatThrownBy { view.board(board.id, null) }.isInstanceOf(BoardException.NotFound::class.java)
        assertThatThrownBy { pins.pin(PinCommand(other, board.id, "C1")) }.isInstanceOf(BoardException.NotFound::class.java)
    }

    @Test
    fun `공개하면 남도 볼 수 있지만 바꿀 수는 없다`() {
        val board = myBoard()
        pins.pin(PinCommand(me, board.id, "C1"))
        manage.publish(me, board.id)

        val shown = view.board(board.id, other)
        assertThat(shown.products.map { it.id.value }).containsExactly("C1")
        assertThat(shown.editable).isFalse()
        assertThatThrownBy { pins.unpin(other, board.id, "C1") }.isInstanceOf(BoardException.NotOwner::class.java)
        assertThatThrownBy { manage.delete(other, board.id) }.isInstanceOf(BoardException.NotOwner::class.java)
    }

    @Test
    fun `다시 비공개로 바꾸면 남에게 보이지 않는다`() {
        val board = myBoard()
        manage.publish(me, board.id)
        manage.hide(me, board.id)

        assertThatThrownBy { view.board(board.id, other) }.isInstanceOf(BoardException.NotFound::class.java)
    }

    @Test
    fun `내 보드 목록은 최근에 만든 순이고 가장 최근에 담은 상품이 대표 사진이다`() {
        val first = myBoard("다이닝")
        val second = myBoard("침실")
        pins.pin(PinCommand(me, second.id, "C1"))
        pins.pin(PinCommand(me, second.id, "C3"))
        manage.create(CreateBoardCommand(other, BoardKind.HOME, "남의 보드"))

        val mine = view.myBoards(me)

        assertThat(mine.map { it.board.id }).containsExactly(second.id, first.id)
        assertThat(mine.first().pinCount).isEqualTo(2)
        assertThat(mine.first().cover?.id?.value).isEqualTo("C3")
        assertThat(mine.last().cover).isNull()
    }

    @Test
    fun `내 모든 보드에 저장한 상품을 중복 없이 모으고 남의 저장은 섞이지 않는다`() {
        val dining = myBoard("다이닝")
        val bedroom = myBoard("침실")
        pins.pin(PinCommand(me, dining.id, "C1"))
        pins.pin(PinCommand(me, dining.id, "C2"))
        pins.pin(PinCommand(me, bedroom.id, "C1"))
        val others = manage.create(CreateBoardCommand(other, BoardKind.HOME, "남의 보드"))
        pins.pin(PinCommand(other, others.id, "C3"))

        assertThat(view.recentlySaved(me, 10)).containsExactlyInAnyOrder("C1", "C2")
        assertThat(view.recentlySaved(me, 1)).hasSize(1)
        assertThat(view.recentlySaved("nobody", 10)).isEmpty()
    }

    @Test
    fun `빼면 보드에서 사라지고 삭제하면 보드가 없어진다`() {
        val board = myBoard()
        pins.pin(PinCommand(me, board.id, "C1"))

        assertThat(pins.unpin(me, board.id, "C1")).isTrue()
        assertThat(view.board(board.id, me).products).isEmpty()

        manage.delete(me, board.id)
        assertThatThrownBy { view.board(board.id, me) }.isInstanceOf(BoardException.NotFound::class.java)
    }
}

private class FakeBoardRepository : BoardRepository {
    private val store = linkedMapOf<String, Board>()

    override fun save(board: Board): Board = board.also { store[it.id] = it }

    override fun findById(id: String): Board? = store[id]
    override fun findDistinctByPhotosSharedOrderByCreatedAtDesc(shared: Boolean, limit: Limit): List<Board> =
        store.values.filter { b -> b.photos().any { it.shared == shared } }.reversed().take(limit.max())

    override fun findByOwnerIdOrderByCreatedAtDesc(ownerId: String): List<Board> =
        store.values.filter { it.ownerId == ownerId }.reversed()  // 같은 시각에 만든 경우에도 넣은 순서의 반대

    override fun findByVisibilityOrderByCreatedAtDesc(visibility: Visibility, limit: Limit): List<Board> =
        store.values.filter { it.visibility == visibility }.reversed().take(limit.max())

    override fun findByOwnerIdInAndVisibilityOrderByCreatedAtDesc(ownerIds: Collection<String>, visibility: Visibility, limit: Limit): List<Board> =
        store.values.filter { it.ownerId in ownerIds && it.visibility == visibility }.reversed().take(limit.max())

    override fun delete(board: Board) {
        store.remove(board.id)
    }
    override fun existsByPhotosAnalysisId(analysisId: String): Boolean = store.values.any { it.hasPhoto(analysisId) }
    override fun findByPhotosAnalysisIdIn(analysisIds: Collection<String>): List<Board> = store.values.filter { b -> analysisIds.any(b::hasPhoto) }
}
