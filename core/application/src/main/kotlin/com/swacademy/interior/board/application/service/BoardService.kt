package com.swacademy.interior.board.application.service

import com.swacademy.interior.analysis.application.port.`in`.DiscardRoomAnalysisUseCase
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
    private val discardAnalysis: DiscardRoomAnalysisUseCase,
) : ManageBoardUseCase, PinProductUseCase, ViewBoardUseCase {

    override fun create(command: CreateBoardCommand): Board =
        boards.save(Board.create(command.memberId, command.kind, command.title))

    override fun rename(memberId: String, boardId: String, title: String): Board =
        ownBoard(memberId, boardId).apply { rename(title) }

    override fun publish(memberId: String, boardId: String): Board =
        ownBoard(memberId, boardId).apply { publish() }

    override fun hide(memberId: String, boardId: String): Board =
        ownBoard(memberId, boardId).apply { hide() }

    /** 추구미 보드를 지우면 올린 사진 파일·분석도 함께 지운다 */
    override fun delete(memberId: String, boardId: String) {
        val board = ownBoard(memberId, boardId)
        val photoIds = board.photos().map { it.analysisId }
        boards.delete(board)
        // 다른 보드에 저장돼 있는 사진(남이 저장한 내 사진, 내가 저장한 남의 사진)은 그대로 둔다
        photoIds.filterNot(boards::existsByPhotosAnalysisId).forEach(discardAnalysis::discard)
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
            val photos = board.photos()
            BoardSummary(
                board = board,
                pinCount = board.pins().size,
                cover = board.pins().lastOrNull()?.let { byId[ProductId(it.itemId)] },
                photoCount = photos.size,
                coverPhotoId = photos.lastOrNull()?.analysisId,
            )
        }
    }

    @Transactional(readOnly = true)
    override fun board(boardId: String, viewerId: String?): BoardView {
        val board = boards.visibleBoard(boardId, viewerId)
        val order = board.pins().map { ProductId(it.itemId) }
        val byId = products.findAllByIds(order).associateBy { it.id }
        return BoardView(board, order.mapNotNull { byId[it] }, editable = board.isOwnedBy(viewerId), photos = board.photos())
    }

    @Transactional(readOnly = true)
    override fun recentlySaved(memberId: String, limit: Int): List<String> =
        boards.findByOwnerIdOrderByCreatedAtDesc(memberId)
            .flatMap { it.pins() }
            .sortedByDescending { it.pinnedAt }
            .map { it.itemId }
            .distinct()
            .take(limit)

    private fun ownBoard(memberId: String, boardId: String): Board = boards.ownBoard(memberId, boardId)
}
