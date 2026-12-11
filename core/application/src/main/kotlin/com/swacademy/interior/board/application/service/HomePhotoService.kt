package com.swacademy.interior.board.application.service

import com.swacademy.interior.analysis.application.port.`in`.MySpaceUseCase
import com.swacademy.interior.analysis.application.port.`in`.SaveMySpaceCommand
import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.board.application.port.`in`.AddInspirationPhotoCommand
import com.swacademy.interior.board.application.port.`in`.HomePhotoUseCase
import com.swacademy.interior.board.application.port.`in`.InspirationPhotoUseCase
import com.swacademy.interior.board.application.port.`in`.UploadHomePhotoCommand
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.BoardPhotoKind
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class HomePhotoService(
    private val boards: BoardRepository,
    private val photos: InspirationPhotoUseCase,
    private val mySpaces: MySpaceUseCase,
) : HomePhotoUseCase {

    override fun upload(command: UploadHomePhotoCommand): MySpace {
        val board = homeBoard(command.memberId)
        val analysis = photos.add(
            AddInspirationPhotoCommand(command.memberId, board.id, command.photo, kind = BoardPhotoKind.MY_HOME, shared = command.shared)
        )
        return mySpaces.save(
            SaveMySpaceCommand(
                memberId = command.memberId,
                analysisId = analysis.id,
                name = command.name,
                space = command.space,
                audience = command.audience,
                replaceSpaceId = command.replaceSpaceId,
            )
        )
    }

    override fun share(memberId: String, analysisId: String, shared: Boolean): Boolean {
        // 내 공간에 있는 사진만 (남의 분석을 번호로 끌어와 공개할 수 없게)
        mySpaces.ofAnalysis(memberId, analysisId) ?: throw RoomAnalysisException.NotFound(analysisId)
        val owned = boards.findByOwnerIdOrderByCreatedAtDesc(memberId).firstOrNull { b -> b.photoOf(analysisId)?.isSaved() == false }
        if (owned != null) return owned.sharePhoto(analysisId, shared)
        if (!shared) return false
        return homeBoard(memberId).addPhoto(analysisId, kind = BoardPhotoKind.MY_HOME, shared = true)
    }

    @Transactional(readOnly = true)
    override fun sharedAnalyses(memberId: String): Set<String> =
        boards.findByOwnerIdOrderByCreatedAtDesc(memberId).flatMap { b -> b.sharedPhotos().map { it.analysisId } }.toSet()

    /** 회원의 "우리 집" 보드 (나만 보는 아카이브). 없으면 만든다 */
    private fun homeBoard(memberId: String): Board =
        boards.findByOwnerIdOrderByCreatedAtDesc(memberId).firstOrNull { it.kind == BoardKind.HOME && it.title == HOME_TITLE }
            ?: boards.save(Board.create(memberId, BoardKind.HOME, HOME_TITLE))

    companion object {
        const val HOME_TITLE = "우리 집"
    }
}
