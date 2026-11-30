package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.recommendation.domain.Recommendation
import com.swacademy.interior.recommendation.domain.RecommendedItem
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank

data class RecommendRequest(
    @field:NotBlank val anchorItemId: String,
    @field:Min(1) @field:Max(50) val topN: Int = 5,
    /** 공간 사진 분석 번호 (선택). 분석이 끝났으면 공간과의 어울림도 점수에 반영 */
    val analysisId: String? = null,
)

data class RecommendationResponse(
    val anchorItemId: String,
    val roomApplied: Boolean,
    val groups: List<GroupResponse>,
) {
    data class GroupResponse(val category: String, val items: List<ItemResponse>)
    data class ItemResponse(
        val itemId: String,
        val name: String,
        val score: Double,
        val reasons: List<String>,
        val hiddenGem: Boolean,
        val reviewCount: Int,
    )
}

// 도메인 → 응답 변환은 매퍼 라이브러리 대신 확장 함수로 명시적으로 쓴다.
fun Recommendation.toResponse() = RecommendationResponse(
    anchorItemId = anchor.id.value,
    roomApplied = roomApplied,
    groups = groups.map { group ->
        RecommendationResponse.GroupResponse(group.category.name, group.items.map { it.toResponse() })
    },
)

private fun RecommendedItem.toResponse() = RecommendationResponse.ItemResponse(
    itemId = product.id.value,
    name = product.name,
    score = Math.round(breakdown.total() * 100) / 100.0,
    reasons = breakdown.reasons(),
    hiddenGem = hiddenGem,
    reviewCount = product.reviewCount,
)
