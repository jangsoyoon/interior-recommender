package com.swacademy.interior.board.application.service

import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException

/*
 * 보드 접근 규칙. 보드를 다루는 서비스가 모두 같은 규칙을 쓰도록 한곳에 둔다.
 */

/** 볼 수 없는 보드는 없는 것처럼 (비공개 보드가 있다는 사실도 숨긴다) */
internal fun BoardRepository.visibleBoard(boardId: String, viewerId: String?): Board {
    val board = findById(boardId) ?: throw BoardException.NotFound(boardId)
    if (!board.isVisibleTo(viewerId)) throw BoardException.NotFound(boardId)
    return board
}

/** 바꾸기는 주인만. 남의 비공개 보드는 없음, 남의 공개 보드는 권한 없음 */
internal fun BoardRepository.ownBoard(memberId: String, boardId: String): Board {
    val board = visibleBoard(boardId, memberId)
    if (!board.isOwnedBy(memberId)) throw BoardException.NotOwner(boardId)
    return board
}

/**
 * 사진 하나를 볼 수 있는 보드: 주인이면 늘, 남이면 그 사진을 집 구경에 올렸거나 (예전 규칙) 보드가 공개일 때.
 * 볼 수 없는 보드는 없는 것처럼(NotFound), 볼 수 있는(또는 집 구경에 올린 사진이 있는) 보드의 다른 사진은 PhotoNotFound
 */
internal fun BoardRepository.boardWithSeeablePhoto(boardId: String, analysisId: String, viewerId: String?): Board {
    val board = findById(boardId) ?: throw BoardException.NotFound(boardId)
    if (board.canSeePhoto(analysisId, viewerId)) return board
    // 집 구경에 올린 사진이 있는 보드라면 보드가 있다는 건 이미 알려져 있다 → 사진만 없다고 한다
    if (board.isVisibleTo(viewerId) || board.sharedPhotos().isNotEmpty()) throw BoardException.PhotoNotFound(analysisId)
    throw BoardException.NotFound(boardId)
}
