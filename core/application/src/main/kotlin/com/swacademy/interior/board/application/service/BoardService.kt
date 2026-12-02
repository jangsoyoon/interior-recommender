package com.swacademy.interior.board.application.service

import com.swacademy.interior.board.application.port.`in`.BoardSummary
import com.swacademy.interior.board.application.port.`in`.BoardView
import com.swacademy.interior.board.application.port.`in`.CreateBoardCommand
import com.swacademy.interior.board.application.port.`in`.ManageBoardUseCase
import com.swacademy.interior.board.application.port.`in`.PinCommand
import com.swacademy.interior.board.application.port.`in`.PinProductUseCase
import com.swacademy.interior.board.application.port.`in`.ViewBoardUseCase
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class BoardService(
    private val boards: BoardRepository,
    private val products: ProductRepository,
) : ManageBoardUseCase, PinProductUseCase, ViewBoardUseCase {

    override fun create(command: CreateBoardCommand): Board =
        boards.save(Board.create(command.memberId, command.kind, command.title))

    override fun rename(memberId: String, boardId: String, title: String): Board =
        ownBoard(memberId, boardId).apply { rename(title) }

    override fun publish(memberId: String, boardId: String): Board =
        ownBoard(memberId, boardId).apply { publish() }

    override fun hide(memberId: String, boardId: String): Board =
        ownBoard(memberId, boardId).apply { hide() }

    override fun delete(memberId: String, boardId: String) {
        boards.delete(ownBoard(memberId, boardId))
    }

    override fun pin(command: PinCommand): Boolean {
        val board = ownBoard(command.memberId, command.boardId)
        products.findById(ProductId(command.itemId)) ?: throw BoardException.ProductNotFound(command.itemId)
        return board.pin(command.itemId, command.analysisId)
    }

    override fun unpin(memberId: String, boardId: String, itemId: String): Boolean =
        ownBoard(memberId, boardId).unpin(itemId)

    @Transactional(readOnly = true)
    override fun myBoards(memberId: String): List<BoardSummary> {
        val mine = boards.findByOwnerIdOrderByCreatedAtDesc(memberId)
        val covers = mine.mapNotNull { it.pins().lastOrNull()?.itemId }.map(::ProductId)
        val byId = products.findAllByIds(covers).associateBy { it.id }
        return mine.map { board ->
            BoardSummary(board, board.pins().size, board.pins().lastOrNull()?.let { byId[ProductId(it.itemId)] })
        }
    }

    @Transactional(readOnly = true)
    override fun board(boardId: String, viewerId: String?): BoardView {
        val board = visibleBoard(boardId, viewerId)
        val order = board.pins().map { ProductId(it.itemId) }
        val byId = products.findAllByIds(order).associateBy { it.id }
        return BoardView(board, order.mapNotNull { byId[it] }, editable = board.isOwnedBy(viewerId))
    }

    /** 볼 수 없는 보드는 없는 것처럼 (비공개 보드가 있다는 사실도 숨긴다) */
    private fun visibleBoard(boardId: String, viewerId: String?): Board {
        val board = boards.findById(boardId) ?: throw BoardException.NotFound(boardId)
        if (!board.isVisibleTo(viewerId)) throw BoardException.NotFound(boardId)
        return board
    }

    /** 바꾸기는 주인만. 남의 비공개 보드는 없음, 남의 공개 보드는 권한 없음 */
    private fun ownBoard(memberId: String, boardId: String): Board {
        val board = visibleBoard(boardId, memberId)
        if (!board.isOwnedBy(memberId)) throw BoardException.NotOwner(boardId)
        return board
    }
}
