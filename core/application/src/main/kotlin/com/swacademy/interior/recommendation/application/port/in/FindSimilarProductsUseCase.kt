package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.RoomPiece
import java.util.UUID

/**
 * 사진 속 가구 하나와 비슷한 상품을 같은 품목 안에서 찾는다 (추구미 사진의 + 버튼).
 * 가구를 잘라낸 사진 벡터가 있으면 상품 사진과 비교하고, 없으면 그 가구의 색·마감·소재로만 찾는다.
 */
interface FindSimilarProductsUseCase {
    fun findSimilar(command: FindSimilarCommand): SimilarProducts
}

class FindSimilarCommand(
    /** 사진 속 가구 (품목, 색, 마감, 소재) */
    val piece: RoomPiece,
    /** 가구 위치를 잘라 만든 CLIP 벡터 (상품 이미지 임베딩과 같은 모델). 없으면 null */
    val pieceImage: FloatArray? = null,
    val limit: Int = 8,
    /** 어떤 방인지. 주면 맞지 않는 상품을 거른다 (AudiencePolicy). 없으면 거르지 않는다 (보드의 + 버튼) */
    val roomFor: Audience? = null,
) {
    init {
        require(limit in 1..50) { "limit은 1~50 사이여야 합니다" }
    }
}

class SimilarProducts(
    val category: Category,
    val items: List<RecommendedItem>,
    val modelVersion: String,
    val recommendationId: String = UUID.randomUUID().toString(),
)
