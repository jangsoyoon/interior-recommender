package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.RoomPiece

/**
 * 마음에 드는 사진 속 가구 하나와 닮은 상품을 "내 공간에 맞춰" 고른다 (사진 ↔ 내 공간 비교의 [찾아보기]).
 * 닮은 정도가 주인공이고, 내 공간의 지금 가구와 색·마감·소재가 맞으면 보조 점수를 더한다 (currentRoomFit).
 * 그 공간을 쓰는 사람(아이 방 등)에 맞지 않는 상품은 거른다
 */
interface FindSimilarInRoomUseCase {
    fun find(command: FindSimilarInRoomCommand): SimilarProducts
}

/**
 * @param piece 사진 속 가구 (품목·색·마감·소재)
 * @param pieceImage 가구를 잘라낸 사진 벡터 (없으면 속성만으로)
 * @param roomAnalysisId 내 공간 사진의 분석
 */
class FindSimilarInRoomCommand(
    val piece: RoomPiece,
    val pieceImage: FloatArray?,
    val roomAnalysisId: String,
    val roomFor: Audience = Audience.ADULT,
    val limit: Int = 12,
) {
    init {
        require(limit in 1..50) { "limit은 1~50 사이여야 합니다" }
    }
}
