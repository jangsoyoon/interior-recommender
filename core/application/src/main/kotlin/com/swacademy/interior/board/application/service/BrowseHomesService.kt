package com.swacademy.interior.board.application.service

import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.board.application.port.`in`.BrowseHomesUseCase
import com.swacademy.interior.board.application.port.`in`.HomeCard
import com.swacademy.interior.board.application.port.`in`.HomeFeed
import com.swacademy.interior.board.application.port.`in`.HomeFeedCommand
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.HomeLook
import com.swacademy.interior.board.domain.HomeMatching
import com.swacademy.interior.board.domain.Visibility
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class BrowseHomesService(
    private val boards: BoardRepository,
    private val analyses: GetRoomAnalysisUseCase,
    private val members: MemberDirectoryUseCase,
) : BrowseHomesUseCase {

    /** 최근 공개 보드 → 보드마다 대표 공간 분석 → 내 공간과 비교 → 모드에 맞게 고르기 */
    override fun feed(command: HomeFeedCommand): HomeFeed {
        val mine = lookOf(analyses.get(command.analysisId))
            ?: throw BoardException.PhotoNotAnalyzed(command.analysisId)

        val publicBoards = boards.findByVisibilityOrderByCreatedAtDesc(Visibility.PUBLIC, Limit.of(CANDIDATE_LIMIT))
            .filterNot { it.isOwnedBy(command.viewerId) }
        // 탈퇴한 회원의 보드는 보여 주지 않는다 (닉네임이 없는 주인)
        val nicknames = members.activeNicknames(publicBoards.map { it.ownerId })
        val candidates = publicBoards
            .filter { it.ownerId in nicknames }
            .mapNotNull { board -> candidateOf(board, command.analysisId) }

        val homes = HomeMatching.pick(mine, candidates, { it.look }, command.mode, command.limit)
            .map { (c, comparison) -> HomeCard(c.board, nicknames.getValue(c.board.ownerId), c.look, comparison, c.photoAnalysisId) }

        return HomeFeed(mine, command.mode, homes, "$VERSION-${command.mode.name.lowercase()}")
    }

    private class Candidate(val board: Board, val look: HomeLook, val photoAnalysisId: String?)

    /**
     * 보드의 대표 공간: 추구미 보드는 가장 최근에 올린 사진, 우리 집 보드는 가장 최근에 담은 상품이 가리키는 공간 사진.
     * 분석이 안 끝났거나 지워졌으면 후보에서 뺀다. 기준 사진과 같은 분석(내가 올린 사진)도 뺀다
     */
    private fun candidateOf(board: Board, baseAnalysisId: String): Candidate? {
        // 보드는 이제 모두 사진을 모은다 (예전 우리 집 보드도). 올린 사진이 없는 예전 우리 집 보드만 담은 상품의 공간 사진을 쓴다
        val photoId = board.photos().lastOrNull()?.analysisId
        val analysisId = photoId
            ?: board.pins().takeIf { board.kind == BoardKind.HOME }?.lastOrNull { it.analysisId != null }?.analysisId
            ?: return null
        if (analysisId == baseAnalysisId) return null
        val look = try {
            lookOf(analyses.get(analysisId))
        } catch (e: RoomAnalysisException.NotFound) {
            null
        } ?: return null
        // 보드에 올린 사진만 화면에 낸다. 담은 상품의 공간 사진은 그 회원의 실제 방이라, 비교에만 쓰고 내보내지 않는다
        return Candidate(board, look, photoId)
    }

    private fun lookOf(analysis: RoomAnalysis): HomeLook? =
        analysis.profile()?.let { HomeLook.of(it, analysis.imageEmbedding()) }

    companion object {
        /** 비교할 최근 공개 보드 수. 보드마다 분석을 하나씩 읽으므로 크게 잡지 않는다 */
        const val CANDIDATE_LIMIT = 200
        const val VERSION = "homes-20261207"
    }
}
