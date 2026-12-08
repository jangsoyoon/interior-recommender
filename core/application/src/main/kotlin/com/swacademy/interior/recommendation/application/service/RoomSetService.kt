package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecommendRoomSetCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendRoomSetUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RoomSet
import com.swacademy.interior.recommendation.application.port.`in`.SetPiece
import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.CategoryRecommendation
import com.swacademy.interior.recommendation.domain.SetComposition
import com.swacademy.interior.recommendation.domain.Recommendation
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.RoomSetPolicy
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 이미 있는 두 단계를 잇는다:
 *  1. 공간만 보고 중심 품목 안에서 순위 (RecommendForRoomUseCase) → 1위가 중심 가구
 *  2. 그 가구 + 같은 공간으로 함께 둘 품목 순위 (RecommendCompatibleItemsUseCase) → 품목마다 1위가 세트
 * 점수 규칙은 두 단계의 것을 그대로 쓴다. 세트만의 새 점수는 없다.
 */
@Service
@Transactional(readOnly = true)
class RoomSetService(
    private val roomContextPort: RoomContextPort,
    private val complementCategories: ComplementCategoryRepository,
    private val recommendForRoom: RecommendForRoomUseCase,
    private val recommendCompatibleItems: RecommendCompatibleItemsUseCase,
) : RecommendRoomSetUseCase {

    override fun recommend(command: RecommendRoomSetCommand): RoomSet {
        val room = roomContextPort.findCompleted(command.analysisId)
            ?: throw RecommendationException.RoomNotReady(command.analysisId)
        val anchors = complementCategories.anchorCategories()
        val centerCategory = command.centerCategory
            ?: RoomSetPolicy.centerCategoryOf(room, anchors)
            ?: throw IllegalStateException("함께 추천할 품목이 정의된 품목이 없습니다")
        if (centerCategory !in anchors) throw RecommendationException.NoComplementCategory(centerCategory)

        val perCategory = command.alternatives + 1
        // 중심 후보는 넉넉히 본다: 1위에 가격이 없을 때 같은 가격대 세트의 중심을 이 안에서 찾는다
        val centers = recommendForRoom.recommend(
            RecommendForRoomCommand(command.analysisId, centerCategory, maxOf(perCategory, CENTER_POOL), command.memberId, command.roomFor)
        ).items
        val center = centers.firstOrNull() ?: throw RecommendationException.NoCandidates(centerCategory)
        val combination = combinationAround(center, perCategory, command)

        // 같은 가격대 세트: 중심 가구에 가격이 있으면 그 조합에서, 없으면 가격이 있는 가구 중 가장 어울리는 것을 중심으로
        val pricedCenter = centers.firstOrNull { it.product.attributes.priceTier != null }
        val samePriceCombination = when (pricedCenter) {
            null -> null
            center -> combination
            else -> combinationAround(pricedCenter, perCategory, command)
        }

        // 세트 구성(어떤 품목을 넣을지)은 가격 무관 세트에서 정하고, 같은 가격대 세트도 같은 품목으로 맞춘다
        val anyPrice = compose(combination.groups.mapNotNull { piece(it, it.items) }, centerCategory, command.size, command.categories)
        val chosen = anyPrice.pieces.map { it.category }
        val samePrice = compose(
            samePriceCombination?.groups?.mapNotNull { piece(it, it.samePriceItems) }.orEmpty(),
            centerCategory,
            command.size,
            chosen,
        )

        return RoomSet(
            analysisId = command.analysisId,
            center = center,
            centerAlternatives = centers.drop(1).take(command.alternatives),
            anyPrice = anyPrice.pieces,
            more = anyPrice.more,
            samePriceCenter = pricedCenter,
            samePrice = samePrice.pieces,
            samePriceMore = samePrice.more,
            recommendationId = combination.recommendationId,
            modelVersion = combination.modelVersion,
        )
    }

    private fun combinationAround(center: RecommendedItem, perCategory: Int, command: RecommendRoomSetCommand): Recommendation =
        recommendCompatibleItems.recommend(
            RecommendCommand(center.product.id, perCategory, command.analysisId, command.memberId, command.roomFor)
        )

    private fun compose(pieces: List<SetPiece>, center: Category, size: Int, wanted: List<Category>?): SetComposition<SetPiece> =
        RoomSetPolicy.composeSet(
            pieces, center, size, wanted,
            category = { it.category },
            scope = { it.pick.product.scope },
            score = { it.pick.breakdown.total() },
        )

    /** 품목 줄의 1위가 세트에 들어가고 나머지는 대신 고를 후보. 줄이 비면 그 품목은 세트에서 뺀다 */
    private fun piece(group: CategoryRecommendation, row: List<RecommendedItem>): SetPiece? {
        val pick = row.firstOrNull() ?: return null
        return SetPiece(group.category, pick, row.drop(1))
    }

    companion object {
        /** 같은 가격대 세트의 중심을 찾을 때 볼 공간 순위 범위 (가구의 절반쯤은 원본에 가격이 없다) */
        const val CENTER_POOL = 20
    }
}
