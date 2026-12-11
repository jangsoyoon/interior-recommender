package com.swacademy.interior.board.application.port.`in`

/** 집구경: 누구나 볼 수 있는 공개 보드, 최근에 만든 순 (빈 보드와 탈퇴한 회원의 보드는 빼고) */
fun interface BrowsePublicBoardsUseCase {
    fun recent(limit: Int): List<PublicBoard>
}

/** 공개 보드 하나 (목록 카드에 필요한 만큼) */
class PublicBoard(
    val summary: BoardSummary,
    val ownerNickname: String,
)
