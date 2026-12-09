package com.swacademy.interior

import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.PieceSource
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.RoomPiece
import org.springframework.stereotype.Component

/**
 * 공간 분석(analysis) → 추천(recommendation) 연결.
 *
 * 두 맥락은 서로의 도메인을 모른다. 추천은 RoomContextPort로 공간 속성만 받고,
 * 이 클래스가 분석 쪽 UseCase를 불러서 추천 쪽 값(RoomContext)으로 바꿔 준다.
 * 두 맥락을 모두 아는 곳은 조립을 맡은 실행 모듈뿐이라 여기에 둔다.
 */
@Component
class RoomContextBridge(
    private val getRoomAnalysis: GetRoomAnalysisUseCase,
) : RoomContextPort {

    /** 없는 분석이면 분석 쪽 NotFound 예외가 그대로 올라가 404로 응답된다 */
    override fun findCompleted(analysisId: String): RoomContext? {
        val analysis = getRoomAnalysis.get(analysisId)
        val profile = analysis.profile() ?: return null
        return RoomContext(
            styles = profile.styles,
            colors = profile.colors,
            finishes = profile.finishes,
            materials = profile.materials,
            imageEmbedding = analysis.imageEmbedding(),
            accentColors = profile.accentColors,
            pieces = profile.furniture.mapIndexed { index, it ->
                RoomPiece(
                    Category(it.category), it.colors, it.finishes, it.materials,
                    source = PieceSource.of(it.source),
                    image = analysis.furnitureEmbedding(index),
                )
            },
        )
    }
}
