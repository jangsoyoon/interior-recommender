package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToMoodPieceCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToMoodPieceUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecommendRoomSetCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendRoomSetUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RoomSet
import com.swacademy.interior.recommendation.application.port.`in`.SetPiece
import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 사진 한 장으로 한 세트.
 * GET /api/v1/room-analyses/{analysisId}/set?center=Beds&alternatives=3&size=6&categories=Nightstands,Area%20Rugs
 *  - center 를 비우면 사진 속 가구를 보고 중심 품목을 고른다 (침실 사진 → 침대)
 *  - size: 중심 가구 포함 세트 크기 (기본 6). categories 를 주면 그 품목만 그 순서대로
 *  - roomFor: adult(기본) / kids / baby. 어른 방에는 아이·아기 상품을 넣지 않는다
 *  - centerProduct: 사용자가 고른 중심 상품. 그 상품을 중심으로 세트를 만든다
 *
 * 결과 화면에서 중심 상품을 고르는 목록
 *  - 추구미 사진 속 가구의 + : GET /{analysisId}/mood-pieces/similar?category=Bookcases (그 가구와 닮은 순)
 *  - 추구미 사진이 없을 때 품목 칩: GET /api/v1/room-analyses/{analysisId}/recommendations?category=... (내 방에 어울리는 순)
 */
@RestController
@RequestMapping("/api/v1/room-analyses")
class RoomSetController(
    private val recommendRoomSet: RecommendRoomSetUseCase,
    private val findSimilarToMoodPiece: FindSimilarToMoodPieceUseCase,
) {
    @GetMapping("/{analysisId}/mood-pieces/similar")
    fun similarToMoodPiece(
        @PathVariable analysisId: String,
        @RequestParam category: String,
        @RequestParam(defaultValue = "12") limit: Int,
        @RequestParam(defaultValue = "adult") roomFor: String,
        /** 평가 스크립트용: 상품마다 점수 성분을 같이 준다 (가중치를 바꿔 다시 줄 세워 보려고) */
        @RequestParam(defaultValue = "false") explain: Boolean,
    ): RoomRecommendationResponse {
        val similar = findSimilarToMoodPiece.find(
            FindSimilarToMoodPieceCommand(analysisId, Category(category), limit, Audience.of(roomFor))
        )
        return RoomRecommendationResponse(
            recommendationId = similar.recommendationId,
            modelVersion = similar.modelVersion,
            analysisId = analysisId,
            category = similar.category.name,
            items = similar.items.map { it.toResponse(explain) },
        )
    }

    @GetMapping("/{analysisId}/set")
    fun set(
        @AuthenticationPrincipal me: MemberPrincipal?,
        @PathVariable analysisId: String,
        @RequestParam(required = false) center: String?,
        @RequestParam(defaultValue = "3") alternatives: Int,
        @RequestParam(defaultValue = "6") size: Int,
        @RequestParam(required = false) categories: List<String>?,
        /** adult(기본) / kids / baby */
        @RequestParam(defaultValue = "adult") roomFor: String,
        /** 추구미(분위기) 사진의 가구를 따를 품목 (예: fromMood=Beds,Bookcases). 없으면 지금 방의 가구를 따른다 */
        @RequestParam(required = false) fromMood: List<String>?,
        @RequestParam(required = false) centerProduct: String?,
    ): RoomSetResponse = recommendRoomSet.recommend(
        RecommendRoomSetCommand(
            analysisId = analysisId,
            centerCategory = center?.takeIf { it.isNotBlank() }?.let(::Category),
            alternatives = alternatives,
            memberId = me?.memberId,
            size = size,
            categories = categories?.filter { it.isNotBlank() }?.map(::Category)?.takeIf { it.isNotEmpty() },
            roomFor = Audience.of(roomFor),
            fromMood = fromMood.orEmpty().filter { it.isNotBlank() }.map(::Category).toSet(),
            centerProductId = centerProduct?.takeIf { it.isNotBlank() }?.let(::ProductId),
        )
    ).toResponse()
}

/**
 * @param anyPrice center 를 중심으로 가격과 상관없이 어울리는 세트
 * @param samePriceCenter 같은 가격대 세트의 중심 가구. center 에 가격이 없으면 가격이 있는 다른 가구일 수 있다
 *        (samePriceUsesOtherCenter = true → 화면에서 "같은 가격대로 맞추면 이 가구 기준"이라고 알려 준다). 못 찾으면 null
 * @param samePrice samePriceCenter 와 같은 가격대(품목 안 4등분)로만 맞춘 세트
 */
data class RoomSetResponse(
    val recommendationId: String,
    val modelVersion: String,
    val analysisId: String,
    val center: RecommendationResponse.ItemResponse,
    val centerAlternatives: List<RecommendationResponse.ItemResponse>,
    val anyPrice: List<SetPieceResponse>,
    /** anyPrice 에 넣지 않은 나머지 품목 ("더 보기") */
    val more: List<SetPieceResponse>,
    val samePriceCenter: RecommendationResponse.ItemResponse?,
    val samePriceUsesOtherCenter: Boolean,
    val samePrice: List<SetPieceResponse>,
    val samePriceMore: List<SetPieceResponse>,
) {
    data class SetPieceResponse(
        val category: String,
        val pick: RecommendationResponse.ItemResponse,
        val alternatives: List<RecommendationResponse.ItemResponse>,
    )
}

fun RoomSet.toResponse() = RoomSetResponse(
    recommendationId = recommendationId,
    modelVersion = modelVersion,
    analysisId = analysisId,
    center = center.toResponse(),
    centerAlternatives = centerAlternatives.map { it.toResponse() },
    anyPrice = anyPrice.map { it.toResponse() },
    more = more.map { it.toResponse() },
    samePriceCenter = samePriceCenter?.toResponse(),
    samePriceUsesOtherCenter = samePriceUsesOtherCenter(),
    samePrice = samePrice.map { it.toResponse() },
    samePriceMore = samePriceMore.map { it.toResponse() },
)

private fun SetPiece.toResponse() = RoomSetResponse.SetPieceResponse(
    category = category.name,
    pick = pick.toResponse(),
    alternatives = alternatives.map { it.toResponse() },
)
