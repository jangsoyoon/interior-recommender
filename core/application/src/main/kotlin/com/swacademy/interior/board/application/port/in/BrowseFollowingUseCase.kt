package com.swacademy.interior.board.application.port.`in`

/** 팔로우 피드: 내가 팔로우한 회원들이 공개한 보드, 최근에 만든 순 */
interface BrowseFollowingUseCase {
    fun boards(memberId: String, limit: Int = 30): List<FollowedBoard>
}

/** 팔로우한 회원의 공개 보드 하나 (목록 카드에 필요한 만큼) */
class FollowedBoard(
    val summary: BoardSummary,
    val ownerNickname: String,
)
