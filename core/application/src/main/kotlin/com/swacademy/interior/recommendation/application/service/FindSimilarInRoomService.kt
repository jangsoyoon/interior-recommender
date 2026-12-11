package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarInRoomCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarInRoomUseCase
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SimilarProducts
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.RecommendationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class FindSimilarInRoomService(
    private val roomContextPort: RoomContextPort,
    private val findSimilarProducts: FindSimilarProductsUseCase,
) : FindSimilarInRoomUseCase {

    /** 내 공간 분석이 아직 안 끝났으면 RoomNotReady */
    override fun find(command: FindSimilarInRoomCommand): SimilarProducts {
        val room = roomContextPort.findCompleted(command.roomAnalysisId)
            ?: throw RecommendationException.RoomNotReady(command.roomAnalysisId)
        return findSimilarProducts.findSimilar(
            FindSimilarCommand(command.piece, command.pieceImage, command.limit, command.roomFor, currentRoom = room),
        )
    }
}
