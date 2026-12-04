package com.swacademy.interior

import com.swacademy.interior.board.application.port.`in`.ViewBoardUseCase
import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.stereotype.Component

/**
 * 보드(board) → 추천(recommendation) 연결.
 * 추천은 "회원이 좋아한 상품"만 알면 되고 보드를 모른다. 이 클래스가 보드 쪽 UseCase로 저장 목록을 읽어 넘긴다.
 * (RoomContextBridge 와 같은 이유로, 두 맥락을 모두 아는 실행 모듈에 둔다)
 */
@Component
class MemberLikesBridge(
    private val viewBoard: ViewBoardUseCase,
) : MemberLikesPort {
    override fun recentlyLiked(memberId: String, limit: Int): List<ProductId> =
        viewBoard.recentlySaved(memberId, limit).map(::ProductId)
}
