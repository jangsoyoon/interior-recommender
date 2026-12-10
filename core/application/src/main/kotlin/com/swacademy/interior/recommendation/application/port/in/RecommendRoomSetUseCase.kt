package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.RoomSetPolicy

/**
 * 사진 한 장으로 한 세트: 공간에 가장 어울리는 중심 가구(침대·식탁 등)를 고르고,
 * 그 가구와 공간 모두에 어울리는 나머지 품목을 하나씩 붙인다.
 * 가격과 상관없는 세트와, 중심 가구와 같은 가격대만으로 맞춘 세트를 함께 준다.
 */
interface RecommendRoomSetUseCase {
    fun recommend(command: RecommendRoomSetCommand): RoomSet
}

/**
 * @param centerCategory 중심 가구 품목. 비우면 사진 속 가구를 보고 고른다 (RoomSetPolicy)
 * @param alternatives 품목마다 대신 고를 수 있는 후보 수 (세트에 들어간 것 말고)
 * @param size 중심 가구를 포함한 세트 크기. 넘치는 품목은 more 로
 * @param categories 세트에 넣을 품목을 직접 고를 때 (이 순서대로). 비우면 가구 → 침구 1개 → 소품 순으로 자동
 */
data class RecommendRoomSetCommand(
    val analysisId: String,
    val centerCategory: Category? = null,
    val alternatives: Int = 3,
    /** 로그인한 회원이면 저장한 상품으로 취향을 반영한다 */
    val memberId: String? = null,
    val size: Int = RoomSetPolicy.DEFAULT_SIZE,
    val categories: List<Category>? = null,
    /** 어떤 방인지 (어른·아이·아기). 맞지 않는 상품은 거른다 (AudiencePolicy) */
    val roomFor: Audience = Audience.ADULT,
    /** 분위기(추구미) 사진의 가구를 따를 품목. 나머지 품목은 지금 방의 가구를 기준으로 찾는다 */
    val fromMood: Set<Category> = emptySet(),
    /** 사용자가 직접 고른 중심 상품. 주면 이 상품을 중심으로 세트를 만든다 (없으면 중심도 추천) */
    val centerProductId: ProductId? = null,
) {
    init {
        require(alternatives in 0..10) { "alternatives는 0~10 사이여야 합니다" }
        require(size in 2..20) { "size는 2~20 사이여야 합니다" }
    }
}

/**
 * @param center 세트의 중심 가구 (공간에 가장 어울리는 것)
 * @param centerAlternatives 중심 가구 대신 고를 수 있는 것 (고르면 그 상품으로 조합 추천을 다시 부른다)
 * @param anyPrice center 를 중심으로 가격과 상관없이 어울리는 순서로 고른 세트
 * @param more anyPrice 에 넣지 않은 나머지 품목 ("더 보기": 세트 크기를 넘은 품목, 대체 묶음에서 밀린 품목)
 * @param samePriceCenter 같은 가격대 세트의 중심 가구. center 에 가격이 있으면 center,
 *        없으면 공간 순위 안에서 가격이 있는 가구 중 가장 어울리는 것. 그런 가구가 없으면 null
 * @param samePrice samePriceCenter 와 같은 가격대(품목 안 4등분)로만 고른 세트. 품목 구성은 anyPrice 를 따른다.
 *        samePriceCenter 가 null 이면 비어 있다
 * @param samePriceMore samePrice 에 넣지 않은 나머지 품목
 */
class RoomSet(
    val analysisId: String,
    val center: RecommendedItem,
    val centerAlternatives: List<RecommendedItem>,
    val anyPrice: List<SetPiece>,
    val more: List<SetPiece>,
    val samePriceCenter: RecommendedItem?,
    val samePrice: List<SetPiece>,
    val samePriceMore: List<SetPiece>,
    val recommendationId: String,
    val modelVersion: String,
) {
    /** 같은 가격대 세트를 만들 수 있는지 (가격을 아는 중심 가구를 찾았을 때만) */
    fun offersSamePrice(): Boolean = samePriceCenter != null

    /** 같은 가격대 세트가 가격 무관 세트와 다른 중심 가구를 쓰는지 (화면에서 "이 가구 기준"이라고 알려 준다) */
    fun samePriceUsesOtherCenter(): Boolean = samePriceCenter != null && samePriceCenter.product != center.product

    /** 세트에 들어간 상품 수 (중심 가구 포함) */
    fun size(): Int = 1 + anyPrice.size
}

/** 세트 속 한 품목: 들어간 상품과 대신 고를 수 있는 후보 */
class SetPiece(
    val category: Category,
    val pick: RecommendedItem,
    val alternatives: List<RecommendedItem>,
)
