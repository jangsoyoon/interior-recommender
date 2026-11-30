package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.domain.ProductId
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/recommendations")
class RecommendationController(
    private val recommendCompatibleItems: RecommendCompatibleItemsUseCase,
) {
    @PostMapping
    fun recommend(@Valid @RequestBody request: RecommendRequest): RecommendationResponse =
        recommendCompatibleItems
            .recommend(RecommendCommand(ProductId(request.anchorItemId), request.topN, request.analysisId))
            .toResponse()
}
