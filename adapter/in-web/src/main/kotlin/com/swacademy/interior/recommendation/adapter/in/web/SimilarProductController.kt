package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToProductUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SimilarToProductCommand
import com.swacademy.interior.recommendation.domain.Audience
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 상품 상세의 "비슷한 상품": GET /api/v1/products/{itemId}/similar?limit=12&roomFor=adult */
@RestController
@RequestMapping("/api/v1/products")
class SimilarProductController(
    private val findSimilarToProduct: FindSimilarToProductUseCase,
) {
    @GetMapping("/{itemId}/similar")
    fun similar(
        @PathVariable itemId: String,
        @RequestParam(defaultValue = "12") limit: Int,
        /** adult / kids / baby. 주지 않으면 거르지 않는다 */
        @RequestParam(required = false) roomFor: String?,
    ): SimilarToProductResponse {
        val result = findSimilarToProduct.similarTo(SimilarToProductCommand(itemId, limit, roomFor?.let(Audience::of)))
        return SimilarToProductResponse(
            recommendationId = result.recommendationId,
            modelVersion = result.modelVersion,
            category = result.category.name,
            items = result.items.map { it.toResponse() },
        )
    }
}

data class SimilarToProductResponse(
    val recommendationId: String,
    val modelVersion: String,
    val category: String,
    val items: List<RecommendationResponse.ItemResponse>,
)
