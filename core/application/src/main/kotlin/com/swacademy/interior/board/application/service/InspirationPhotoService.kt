package com.swacademy.interior.board.application.service

import com.swacademy.interior.analysis.application.port.`in`.DiscardRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.FindInPhotoUseCase
import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisCommand
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.board.application.port.`in`.AddInspirationPhotoCommand
import com.swacademy.interior.board.application.port.`in`.InspirationPhotoUseCase
import com.swacademy.interior.board.application.port.`in`.PhotoPiece
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.BoardPhotoKind
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 추구미 사진. 사진 저장·분석은 공간 분석 UseCase에 맡기고, 여기서는 보드 규칙(주인·공개 여부·붙은 사진인지)만 지킨다.
 */
@Service
@Transactional
class InspirationPhotoService(
    private val boards: BoardRepository,
    private val requestAnalysis: RequestRoomAnalysisUseCase,
    private val getAnalysis: GetRoomAnalysisUseCase,
    private val discardAnalysis: DiscardRoomAnalysisUseCase,
    private val photoStorage: PhotoStoragePort,
    private val findInPhoto: FindInPhotoUseCase,
) : InspirationPhotoUseCase {

    override fun add(command: AddInspirationPhotoCommand): RoomAnalysis {
        val board = boards.ownBoard(command.memberId, command.boardId)
        board.checkPhotoSlot()  // 못 붙일 사진이면 파일을 저장하기 전에 거절

        // 추구미 사진 한 장 = 그 사진을 공간 사진으로 보는 분석 하나 (가구 위치까지 나와서 "+ 비슷한 상품"에 쓴다)
        val analysis = requestAnalysis.request(RequestRoomAnalysisCommand(roomPhoto = command.photo))
        board.addPhoto(analysis.id, credit = command.credit, kind = command.kind, shared = command.shared)
        return analysis
    }

    /**
     * 보드에서 빼면 사진 파일과 분석 기록까지 지운다 (내 방·취향 사진이 서버에 남지 않게).
     * 다만 다른 보드에도 붙어 있는 사진(저장해 온 사진, 남이 저장해 간 공개 사진)과
     * 내 공간에 저장해 둔 사진은 지우지 않는다 (내 공간 쪽은 DiscardRoomAnalysisUseCase 가 지킨다)
     */
    override fun remove(memberId: String, boardId: String, analysisId: String): Boolean {
        val removed = boards.ownBoard(memberId, boardId).removePhoto(analysisId)
        if (removed && !boards.existsByPhotosAnalysisId(analysisId)) discardAnalysis.discard(analysisId)
        return removed
    }

    override fun markPhoto(memberId: String, boardId: String, analysisId: String, kind: BoardPhotoKind): Boolean {
        val board = boards.ownBoard(memberId, boardId)
        if (!board.hasPhoto(analysisId)) throw BoardException.PhotoNotFound(analysisId)
        return board.markPhoto(analysisId, kind)
    }

    override fun sharePhoto(memberId: String, boardId: String, analysisId: String, shared: Boolean): Boolean {
        val board = boards.ownBoard(memberId, boardId)
        if (!board.hasPhoto(analysisId)) throw BoardException.PhotoNotFound(analysisId)
        return board.sharePhoto(analysisId, shared)
    }

    override fun save(memberId: String, targetBoardId: String, sourceBoardId: String, analysisId: String): Boolean {
        val target = boards.ownBoard(memberId, targetBoardId)
        if (target.kind != BoardKind.INSPIRATION) throw BoardException.PhotoNotAllowed(targetBoardId)
        // 남의 사진은 집 구경에 올린 것만 저장해 올 수 있다
        val source = boards.boardWithSeeablePhoto(sourceBoardId, analysisId, memberId)
        return target.savePhoto(source, analysisId)
    }

    override fun unsave(memberId: String, analysisId: String): Int =
        boards.findByOwnerIdOrderByCreatedAtDesc(memberId)
            .filter { b -> b.photoOf(analysisId)?.isSaved() == true }
            .count { it.removePhoto(analysisId) }

    @Transactional(readOnly = true)
    override fun photo(boardId: String, analysisId: String, viewerId: String?): StoredPhoto {
        val analysis = visiblePhoto(boardId, analysisId, viewerId)
        return photoStorage.read(analysis.roomPhotoPath) ?: throw BoardException.PhotoNotFound(analysisId)
    }

    @Transactional(readOnly = true)
    override fun piece(boardId: String, analysisId: String, index: Int, viewerId: String?): PhotoPiece {
        val analysis = visiblePhoto(boardId, analysisId, viewerId)
        val profile = analysis.profile() ?: throw BoardException.PhotoNotAnalyzed(analysisId)
        val furniture = profile.furniture.getOrNull(index) ?: throw BoardException.PieceNotFound(analysisId, index)
        return PhotoPiece(furniture, analysis.furnitureEmbedding(index))
    }

    /** 보드를 볼 수 있고 그 보드에 붙은 사진의 분석. 아니면 없는 것처럼 */
    override fun findInPhoto(boardId: String, analysisId: String, category: String, viewerId: String?): Int? {
        visiblePhoto(boardId, analysisId, viewerId)
        return findInPhoto.find(analysisId, category)
    }

    /** 주인이거나 집 구경에 올린 사진이면 볼 수 있다. 아니면 없는 것처럼 */
    private fun visiblePhoto(boardId: String, analysisId: String, viewerId: String?): RoomAnalysis {
        boards.boardWithSeeablePhoto(boardId, analysisId, viewerId)
        return try {
            getAnalysis.get(analysisId)
        } catch (e: RoomAnalysisException.NotFound) {
            throw BoardException.PhotoNotFound(analysisId)
        }
    }
}
