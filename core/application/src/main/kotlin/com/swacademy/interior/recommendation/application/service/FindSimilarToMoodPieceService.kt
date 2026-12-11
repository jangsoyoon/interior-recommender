package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToMoodPieceCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToMoodPieceUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SimilarProducts
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.PieceSource
import com.swacademy.interior.recommendation.domain.RecommendationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class FindSimilarToMoodPieceService(
    private val roomContextPort: RoomContextPort,
    private val findSimilarProducts: FindSimilarProductsUseCase,
) : FindSimilarToMoodPieceUseCase {

    /**
     * 원하는 스타일 사진에 그 품목 가구가 없으면 NoCandidates (화면은 + 가 있는 가구만 보여 준다).
     * 닮은 순서가 주인공이고, 지금 공간 가구와 색·마감·소재가 맞으면 작게 더 준다 (currentRoom)
     */
    override fun find(command: FindSimilarToMoodPieceCommand): SimilarProducts {
        val room = roomContextPort.findCompleted(command.analysisId)
            ?: throw RecommendationException.RoomNotReady(command.analysisId)
        val piece = room.pieces.firstOrNull { it.category == command.category && it.source == PieceSource.MOOD }
            ?: throw RecommendationException.NoCandidates(command.category)
        return findSimilarProducts.findSimilar(FindSimilarCommand(piece, piece.image, command.limit, command.roomFor, currentRoom = room))
    }
}
