package com.swacademy.interior.board.application.port.`in`

import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.recommendation.domain.Product

/** 내 보드 만들기·바꾸기 (주인만) */
interface ManageBoardUseCase {
    fun create(command: CreateBoardCommand): Board

    fun rename(memberId: String, boardId: String, title: String): Board

    /** 공개로 바꾸면 다른 회원이 볼 수 있다 (다른 집 구경 피드는 다음 단계) */
    fun publish(memberId: String, boardId: String): Board

    fun hide(memberId: String, boardId: String): Board

    fun delete(memberId: String, boardId: String)
}

data class CreateBoardCommand(
    val memberId: String,
    val kind: BoardKind,
    val title: String,
)

/** 보드에 상품 담기·빼기 (주인만) */
interface PinProductUseCase {
    /** @return 새로 담았으면 true, 이미 담겨 있었으면 false */
    fun pin(command: PinCommand): Boolean

    /** @return 실제로 뺐으면 true */
    fun unpin(memberId: String, boardId: String, itemId: String): Boolean
}

data class PinCommand(
    val memberId: String,
    val boardId: String,
    val itemId: String,
    /** 어떤 공간 분석 화면에서 담았는지 (선택) */
    val analysisId: String? = null,
)

/** 보드 보기. 비공개 보드는 주인만 */
interface ViewBoardUseCase {
    /** 내 보드 목록 (최근에 만든 순) */
    fun myBoards(memberId: String): List<BoardSummary>

    /** @param viewerId 로그인하지 않았으면 null */
    fun board(boardId: String, viewerId: String?): BoardView
}

/** 보드와 담은 상품 (담은 순서대로). 카탈로그에서 사라진 상품은 빠진다 */
class BoardView(
    val board: Board,
    val products: List<Product>,
    val editable: Boolean,
)

class BoardSummary(
    val board: Board,
    val pinCount: Int,
    /** 목록에서 보여 줄 대표 사진 (가장 최근에 담은 상품) */
    val cover: Product?,
)
