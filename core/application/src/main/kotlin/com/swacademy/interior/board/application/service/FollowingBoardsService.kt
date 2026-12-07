package com.swacademy.interior.board.application.service

import com.swacademy.interior.board.application.port.`in`.BoardSummary
import com.swacademy.interior.board.application.port.`in`.BrowseFollowingUseCase
import com.swacademy.interior.board.application.port.`in`.FollowedBoard
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class FollowingBoardsService(
    private val boards: BoardRepository,
    private val products: ProductRepository,
    private val follows: FollowUseCase,
) : BrowseFollowingUseCase {

    /** 팔로우한 회원(탈퇴한 회원 제외) → 그들의 공개 보드 → 대표 상품·사진을 붙인 카드 */
    override fun boards(memberId: String, limit: Int): List<FollowedBoard> {
        require(limit in 1..100) { "limit은 1~100 사이여야 합니다" }
        val nicknames = follows.following(memberId).associate { it.id to it.nickname }
        if (nicknames.isEmpty()) return emptyList()
        val found = boards.findByOwnerIdInAndVisibilityOrderByCreatedAtDesc(nicknames.keys, Visibility.PUBLIC, Limit.of(limit))
        val covers = products.findAllByIds(found.mapNotNull { it.pins().lastOrNull()?.itemId }.map(::ProductId))
            .associateBy { it.id }
        return found.map { board ->
            val photos = board.photos()
            val summary = BoardSummary(
                board = board,
                pinCount = board.pins().size,
                cover = board.pins().lastOrNull()?.let { covers[ProductId(it.itemId)] },
                photoCount = photos.size,
                coverPhotoId = photos.lastOrNull()?.analysisId,
            )
            FollowedBoard(summary, nicknames.getValue(board.ownerId))
        }
    }
}
