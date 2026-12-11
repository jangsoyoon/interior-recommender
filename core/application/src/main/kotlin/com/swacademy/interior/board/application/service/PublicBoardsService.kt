package com.swacademy.interior.board.application.service

import com.swacademy.interior.board.application.port.`in`.BoardSummary
import com.swacademy.interior.board.application.port.`in`.BrowsePublicBoardsUseCase
import com.swacademy.interior.board.application.port.`in`.PublicBoard
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class PublicBoardsService(
    private val boards: BoardRepository,
    private val products: ProductRepository,
    private val members: MemberDirectoryUseCase,
) : BrowsePublicBoardsUseCase {

    override fun recent(limit: Int): List<PublicBoard> {
        require(limit in 1..100) { "limit은 1~100 사이여야 합니다" }
        // 빈 보드·탈퇴한 회원의 보드를 걸러도 limit 개가 남도록 넉넉히 읽는다
        val found = boards.findByVisibilityOrderByCreatedAtDesc(Visibility.PUBLIC, Limit.of(limit * OVERFETCH))
            .filter { it.photos().isNotEmpty() || it.pins().isNotEmpty() }
        val nicknames = members.activeNicknames(found.map { it.ownerId }.distinct())
        val shown = found.filter { it.ownerId in nicknames }.take(limit)
        val covers = products.findAllByIds(shown.mapNotNull { it.pins().lastOrNull()?.itemId }.map(::ProductId))
            .associateBy { it.id }
        return shown.map { board ->
            val photos = board.photos()
            val summary = BoardSummary(
                board = board,
                pinCount = board.pins().size,
                cover = board.pins().lastOrNull()?.let { covers[ProductId(it.itemId)] },
                photoCount = photos.size,
                coverPhotoId = photos.lastOrNull()?.analysisId,
            )
            PublicBoard(summary, nicknames.getValue(board.ownerId))
        }
    }

    companion object {
        private const val OVERFETCH = 3
    }
}
