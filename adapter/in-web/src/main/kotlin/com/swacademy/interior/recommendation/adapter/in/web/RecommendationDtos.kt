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
    /** 어떤 방인지: adult(기본) / kids / baby. 맞지 않는 상품은 거른다 */
    val roomFor: String? = null,
)

data class RecommendationResponse(
    /** 화면이 노출·클릭을 기록할 때 그대로 돌려보내는 값 */
    val recommendationId: String,
    val modelVersion: String,
    val anchor: ProductSummaryResponse,
    val roomApplied: Boolean,
    /** 기준 상품의 가격대 (BUDGET·MID_RANGE·PREMIUM·LUXURY, 품목 안 4등분). 모르면 null → 같은 가격대 조합 없음 */
    val anchorPriceTier: String?,
    val groups: List<GroupResponse>,
) {
    /**
     * @param items 가격과 상관없이 어울리는 순서
     * @param samePriceItems 기준 상품과 같은 가격대 안에서만 고른 줄 (anchorPriceTier 가 null 이면 비어 있다)
     */
    data class GroupResponse(val category: String, val items: List<ItemResponse>, val samePriceItems: List<ItemResponse>)
    data class ItemResponse(
        val itemId: String,
        val name: String,
        /** 품목 (화면이 저장할 보드 이름을 추측할 때: Nightstands → 침실) */
        val category: String,
        val imageUrl: String?,
        val score: Double,
        val reasons: List<String>,
        val hiddenGem: Boolean,
        val reviewCount: Int,
        /** 아마존 전체 평점 수. 화면은 이 값을 보여 준다 (리뷰 수는 우리 데이터에 남은 본문 리뷰만이라 인기를 줄여 보임) */
        val ratingCount: Int,
        /** 품목 안 가격대. 가격을 모르면 null */
        val priceTier: String?,
        /** 누구를 위한 상품인지: ADULT / KIDS / BABY */
        val audience: String,
        /** 판매가 (시연용 원화). 모르면 null */
        val priceKrw: Int? = null,
        /** true 면 원본 가격이 없어 품목 중앙값으로 정한 예상가 */
        val priceEstimated: Boolean = false,
        /** 점수 성분별 점수 (평가 스크립트가 explain=true 로 물을 때만). 화면은 쓰지 않는다 */
        val components: List<ScorePartResponse>? = null,
    )

    data class ScorePartResponse(val kind: String, val points: Double)
}

// 도메인 → 응답 변환은 매퍼 라이브러리 대신 확장 함수로 명시적으로 쓴다.
fun Recommendation.toResponse() = RecommendationResponse(
    recommendationId = recommendationId,
    modelVersion = modelVersion,
    anchor = anchor.toSummary(),
    roomApplied = roomApplied,
    anchorPriceTier = anchor.attributes.priceTier?.name,
    groups = groups.map { group ->
        RecommendationResponse.GroupResponse(
            category = group.category.name,
            items = group.items.map { it.toResponse() },
            samePriceItems = group.samePriceItems.map { it.toResponse() },
        )
    },
)

fun RecommendedItem.toResponse(explain: Boolean) = toResponse().let { item ->
    if (!explain) item
    else item.copy(components = breakdown.components.map { RecommendationResponse.ScorePartResponse(it.kind.name, it.points) })
}

fun RecommendedItem.toResponse() = RecommendationResponse.ItemResponse(
    itemId = product.id.value,
    name = product.name,
    category = product.category.name,
    imageUrl = product.imageUrl,
    score = Math.round(breakdown.total() * 100) / 100.0,
    reasons = breakdown.reasons(),
    hiddenGem = hiddenGem,
    reviewCount = product.reviewCount,
    ratingCount = product.popularity(),
    priceTier = product.attributes.priceTier?.name,
    audience = product.audience.name,
    priceKrw = product.price?.krw,
    priceEstimated = product.price?.estimated ?: false,
)
