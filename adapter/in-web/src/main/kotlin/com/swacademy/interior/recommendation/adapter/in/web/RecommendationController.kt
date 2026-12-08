package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RoomRecommendation
import com.swacademy.interior.recommendation.application.port.`in`.BeddingColorSuggestion
import com.swacademy.interior.recommendation.application.port.`in`.SuggestBeddingColorsCommand
import com.swacademy.interior.recommendation.application.port.`in`.SuggestBeddingColorsUseCase
import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductId
import jakarta.validation.Valid
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1")
class RecommendationController(
    private val recommendCompatibleItems: RecommendCompatibleItemsUseCase,
    private val recommendForRoom: RecommendForRoomUseCase,
    private val suggestBeddingColors: SuggestBeddingColorsUseCase,
) {
    /** 기준 상품(+ 선택: 공간)에 어울리는 상품을 품목별로. 로그인했으면 저장한 상품으로 취향을 반영 */
    @PostMapping("/recommendations")
    fun recommend(
        @AuthenticationPrincipal me: MemberPrincipal?,
        @Valid @RequestBody request: RecommendRequest,
    ): RecommendationResponse =
        recommendCompatibleItems
            .recommend(
                RecommendCommand(ProductId(request.anchorItemId), request.topN, request.analysisId, me?.memberId, Audience.of(request.roomFor))
            )
            .toResponse()

    /** 사진으로 시작: 분석된 공간에 어울리는 상품을 한 품목 안에서 (예: 이 방에 어울리는 식탁) */
    @GetMapping("/room-analyses/{analysisId}/recommendations")
    fun recommendForRoom(
        @AuthenticationPrincipal me: MemberPrincipal?,
        @PathVariable analysisId: String,
        @RequestParam(defaultValue = "Tables") category: String,
        @RequestParam(defaultValue = "12") limit: Int,
        /** adult(기본) / kids / baby */
        @RequestParam(defaultValue = "adult") roomFor: String,
    ): RoomRecommendationResponse =
        recommendForRoom.recommend(RecommendForRoomCommand(analysisId, Category(category), limit, me?.memberId, Audience.of(roomFor))).toResponse()

    /**
     * 사진으로 시작: 이 공간에 어울리는 이불 색 (톤 맞춤 / 부드러운 대비 / 포인트) 과 색마다 그 색의 침구.
     * 침구 품목 이름은 카탈로그 데이터에서 오므로 여기서 기본값을 정하고, 바꿀 수 있게 해 둔다
     */
    @GetMapping("/room-analyses/{analysisId}/bedding-colors")
    fun suggestBeddingColors(
        @PathVariable analysisId: String,
        @RequestParam(defaultValue = DEFAULT_BEDDING) categories: List<String>,
        @RequestParam(defaultValue = "4") limit: Int,
    ): BeddingColorResponse =
        suggestBeddingColors.suggest(SuggestBeddingColorsCommand(analysisId, categories.map(::Category), limit)).toResponse()

    companion object {
        const val DEFAULT_BEDDING = "Comforter Sets,Duvet Cover Sets,Quilt Sets"
    }
}

data class BeddingColorResponse(
    val recommendationId: String,
    val modelVersion: String,
    val analysisId: String,
    val palette: List<ColorPickResponse>,
) {
    data class ColorPickResponse(
        /** TONAL(톤 맞춤), SOFT_CONTRAST(부드러운 대비), ACCENT(포인트) */
        val role: String,
        val color: String,
        val reason: String,
        val items: List<RecommendationResponse.ItemResponse>,
    )
}

fun BeddingColorSuggestion.toResponse() = BeddingColorResponse(
    recommendationId = recommendationId,
    modelVersion = modelVersion,
    analysisId = analysisId,
    palette = picks.map {
        BeddingColorResponse.ColorPickResponse(
            role = it.suggestion.role.name,
            color = it.suggestion.color,
            reason = it.suggestion.reason,
            items = it.items.map { item -> item.toResponse() },
        )
    },
)

data class RoomRecommendationResponse(
    val recommendationId: String,
    val modelVersion: String,
    val analysisId: String,
    val category: String,
    val items: List<RecommendationResponse.ItemResponse>,
)

fun RoomRecommendation.toResponse() = RoomRecommendationResponse(
    recommendationId = recommendationId,
    modelVersion = modelVersion,
    analysisId = analysisId,
    category = category.name,
    items = items.map { it.toResponse() },
)
