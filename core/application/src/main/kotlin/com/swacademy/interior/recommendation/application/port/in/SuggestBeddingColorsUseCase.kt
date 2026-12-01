package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ColorSuggestion
import com.swacademy.interior.recommendation.domain.RecommendedItem
import java.util.UUID

/**
 * 공간 사진에 어울리는 침구 색을 제안하고, 색마다 그 색의 침구 상품을 추천한다.
 * (예: 톤 맞춤 White → 흰색 이불 세트, 포인트 Green → 초록 이불 커버)
 */
interface SuggestBeddingColorsUseCase {
    fun suggest(command: SuggestBeddingColorsCommand): BeddingColorSuggestion
}

data class SuggestBeddingColorsCommand(
    val analysisId: String,
    /** 색을 찾을 침구 품목 (이불 세트, 이불 커버, 퀼트 등). 품목 이름은 데이터에서 오므로 호출하는 쪽이 정한다 */
    val categories: List<Category>,
    val limitPerColor: Int = 4,
) {
    init {
        require(categories.isNotEmpty()) { "침구 품목을 하나 이상 지정해야 합니다" }
        require(limitPerColor in 1..20) { "limitPerColor는 1~20 사이여야 합니다" }
    }
}

class ColorPick(
    val suggestion: ColorSuggestion,
    val items: List<RecommendedItem>,
)

class BeddingColorSuggestion(
    val analysisId: String,
    val picks: List<ColorPick>,
    val modelVersion: String,
    val recommendationId: String = UUID.randomUUID().toString(),
)
