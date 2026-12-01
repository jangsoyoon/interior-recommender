package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RoomRecommendation
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductId
import jakarta.validation.Valid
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
) {
    /** 기준 상품(+ 선택: 공간)에 어울리는 상품을 품목별로 */
    @PostMapping("/recommendations")
    fun recommend(@Valid @RequestBody request: RecommendRequest): RecommendationResponse =
        recommendCompatibleItems
            .recommend(RecommendCommand(ProductId(request.anchorItemId), request.topN, request.analysisId))
            .toResponse()

    /** 사진으로 시작: 분석된 공간에 어울리는 상품을 한 품목 안에서 (예: 이 방에 어울리는 식탁) */
    @GetMapping("/room-analyses/{analysisId}/recommendations")
    fun recommendForRoom(
        @PathVariable analysisId: String,
        @RequestParam(defaultValue = "Tables") category: String,
        @RequestParam(defaultValue = "12") limit: Int,
    ): RoomRecommendationResponse =
        recommendForRoom.recommend(RecommendForRoomCommand(analysisId, Category(category), limit)).toResponse()
}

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
