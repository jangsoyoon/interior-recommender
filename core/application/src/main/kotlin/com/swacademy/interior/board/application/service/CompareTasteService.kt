package com.swacademy.interior.board.application.service

import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.MySpaceUseCase
import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.RoomProfile
import com.swacademy.interior.analysis.domain.TasteGap
import com.swacademy.interior.board.application.port.`in`.ComparePhotoCommand
import com.swacademy.interior.board.application.port.`in`.CompareTasteUseCase
import com.swacademy.interior.board.application.port.`in`.TasteComparison
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.BoardPhotoKind
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 사진(들)의 분석 결과와 내 공간 사진의 분석 결과를 견준다 */
@Service
@Transactional(readOnly = true)
class CompareTasteService(
    private val boards: BoardRepository,
    private val analyses: GetRoomAnalysisUseCase,
    private val mySpaces: MySpaceUseCase,
) : CompareTasteUseCase {

    override fun comparePhoto(command: ComparePhotoCommand): TasteComparison {
        // 내 보드 사진이거나 집 구경에 올라온 사진만 (볼 수 없는 사진은 없는 것처럼)
        boards.boardWithSeeablePhoto(command.boardId, command.analysisId, command.memberId)
        val space = ownSpace(command.memberId, command.spaceId)
        if (space.analysisId == command.analysisId) return TasteComparison(space, null, 0, TasteComparison.NotReady.SAME_PHOTO)
        return compare(space, listOf(command.analysisId))
    }

    override fun compareCollected(memberId: String, spaceId: String): TasteComparison {
        val space = ownSpace(memberId, spaceId)
        // 최근에 만든 보드부터, 우리 집 사진은 빼고 스타일 사진만
        val photos = boards.findByOwnerIdOrderByCreatedAtDesc(memberId)
            .filter { it.kind == BoardKind.INSPIRATION }
            .flatMap { b -> b.photos().filter { it.kind == BoardPhotoKind.STYLE }.sortedByDescending { it.addedAt } }
            .map { it.analysisId }
            .filter { it != space.analysisId }
            .distinct()
            .take(COLLECTED_LIMIT)
        return compare(space, photos)
    }

    private fun compare(space: MySpace, photoIds: List<String>): TasteComparison {
        if (photoIds.isEmpty()) return TasteComparison(space, null, 0, TasteComparison.NotReady.NO_PHOTOS)
        val profiles: List<RoomProfile?> = photoIds.map { id -> runCatching { analyses.get(id).profile() }.getOrNull() }
        val ready = profiles.filterNotNull()
        val pending = profiles.size - ready.size
        if (ready.isEmpty()) return TasteComparison(space, null, pending, TasteComparison.NotReady.PHOTO_ANALYZING)
        val room = runCatching { analyses.get(space.analysisId).profile() }.getOrNull()
            ?: return TasteComparison(space, null, pending, TasteComparison.NotReady.SPACE_ANALYZING)
        return TasteComparison(space, TasteGap.compare(ready, room), pending)
    }

    private fun ownSpace(memberId: String, spaceId: String): MySpace =
        mySpaces.list(memberId).firstOrNull { it.id == spaceId } ?: throw RoomAnalysisException.SpaceNotFound(spaceId)

    companion object {
        /** 모아 둔 사진으로 견줄 때 최대 몇 장까지 (최근 것부터) */
        const val COLLECTED_LIMIT = 12
    }
}
