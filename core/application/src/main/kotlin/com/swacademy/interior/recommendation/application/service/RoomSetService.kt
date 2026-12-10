package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarProductsUseCase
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
import com.swacademy.interior.recommendation.domain.Recommendation
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.RoomSetPolicy
import com.swacademy.interior.recommendation.domain.SetComposition
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 사진 한 장으로 한 세트. 추구미 사진이 있느냐에 따라 세트에 넣을 품목이 다르다.
 *
 * 추구미 사진이 있으면: 세트 품목 = 추구미에서 고른 가구 (안 골랐으면 추구미 사진 속 가구 전부). 다른 품목은 넣지 않는다.
 *  품목마다 추구미 사진 속 그 가구와 닮은 상품 순위 → 1위. 우선순위가 가장 높은 품목(침대 > 책상 > 식탁 …)이 중심
 *
 * 추구미 사진이 없으면: 지금 방 기준
 *  1. 공간만 보고 중심 품목 안에서 순위 (RecommendForRoomUseCase) → 1위가 중심 가구
 *  2. 그 가구 + 같은 공간으로 품목 짝 목록의 품목마다 순위 → 품목마다 1위, 세트 크기만큼
 *
 * 점수 규칙은 각 단계의 것을 그대로 쓴다. 세트만의 새 점수는 없다.
 */
@Service
@Transactional(readOnly = true)
class RoomSetService(
    private val roomContextPort: RoomContextPort,
    private val complementCategories: ComplementCategoryRepository,
    private val recommendForRoom: RecommendForRoomUseCase,
    private val recommendCompatibleItems: RecommendCompatibleItemsUseCase,
    private val findSimilarProducts: FindSimilarProductsUseCase,
) : RecommendRoomSetUseCase {

    override fun recommend(command: RecommendRoomSetCommand): RoomSet {
        val stored = roomContextPort.findCompleted(command.analysisId)
            ?: throw RecommendationException.RoomNotReady(command.analysisId)
        val inMood = stored.moodCategories()
        val setCategories = when {
            command.fromMood.isNotEmpty() -> inMood.filter { it in command.fromMood }
            command.categories != null -> emptyList() // 품목을 직접 정한 요청은 지금 방 기준 그대로
            else -> inMood
        }
        return if (setCategories.isEmpty()) roomBasedSet(stored.followingMoodFor(emptySet()), command)
        else moodSet(stored.followingMoodFor(setCategories.toSet()), setCategories, command)
    }

    /**
     * 추구미 사진 속 가구로만 만드는 세트. room 은 세트 품목을 추구미 가구로 남겨 둔 공간.
     * 품목마다 추구미 사진 속 그 가구와 닮은 순 (FindSimilarProductsUseCase). 중심 가구와의 어울림은 따로 보지 않는다:
     * 추구미 사진의 가구들은 이미 한 방에 같이 놓여 어울리는 조합이라, 각각 닮은 걸 고르면 조합도 닮는다.
     * (어울림 점수를 섞었더니 흰 책장 사진에서 철제 침대와 어울리는 인더스트리얼 책장이 앞섰다)
     */
    private fun moodSet(room: RoomContext, setCategories: List<Category>, command: RecommendRoomSetCommand): RoomSet {
        val centerCategory = command.centerCategory?.takeIf { it in setCategories }
            ?: RoomSetPolicy.centerCategoryOf(room, setCategories)
            ?: setCategories.first()
        val perCategory = command.alternatives + 1
        val rows = setCategories.associateWith { category ->
            room.pieceOf(category)?.let { piece ->
                findSimilarProducts.findSimilar(FindSimilarCommand(piece, piece.image, SIMILAR_POOL, command.roomFor))
            }
        }

        val centerRow = rows[centerCategory] ?: throw RecommendationException.NoCandidates(centerCategory)
        val centers = centerRow.items
        val center = centers.firstOrNull() ?: throw RecommendationException.NoCandidates(centerCategory)
        // 같은 가격대 세트: 가격을 아는 가장 닮은 중심 가구와 같은 가격대만 (중심 가구에 가격이 없으면 그다음 것)
        val pricedCenter = centers.firstOrNull { it.product.attributes.priceTier != null }
        val tier = pricedCenter?.product?.attributes?.priceTier

        // 중심이 아닌 품목: 추구미 사진 속 순서대로. 후보가 없는 품목은 빠진다
        val others = setCategories.filterNot { it == centerCategory }
        fun pieces(filter: (RecommendedItem) -> Boolean) = others.mapNotNull { category ->
            val row = rows[category]?.items.orEmpty().filter(filter).take(perCategory)
            row.firstOrNull()?.let { SetPiece(category, it, row.drop(1)) }
        }
        val anyPrice = pieces { true }
        val samePrice = if (tier == null) emptyList() else pieces { it.product.attributes.priceTier == tier }

        return RoomSet(
            analysisId = command.analysisId,
            center = center,
            centerAlternatives = centers.drop(1).take(command.alternatives),
            anyPrice = anyPrice,
            more = emptyList(),
            samePriceCenter = pricedCenter,
            samePrice = samePrice,
            samePriceMore = emptyList(),
            recommendationId = centerRow.recommendationId,
            modelVersion = centerRow.modelVersion,
        )
    }

    /** 추구미 사진이 없을 때: 지금 방 기준으로 중심 가구와 품목 짝 목록의 품목들 */
    private fun roomBasedSet(room: RoomContext, command: RecommendRoomSetCommand): RoomSet {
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

        fun around(c: RecommendedItem) = recommendCompatibleItems.recommend(
            RecommendCommand(c.product.id, perCategory, command.analysisId, command.memberId, command.roomFor)
        )
        val combination = around(center)
        // 같은 가격대 세트: 중심 가구에 가격이 있으면 그 조합에서, 없으면 가격이 있는 가구 중 가장 어울리는 것을 중심으로
        val pricedCenter = centers.firstOrNull { it.product.attributes.priceTier != null }
        val samePriceCombination = when (pricedCenter) {
            null -> null
            center -> combination
            else -> around(pricedCenter)
        }

        // 세트 구성(어떤 품목을 넣을지)은 가격 무관 세트에서 정하고, 같은 가격대 세트도 같은 품목으로 맞춘다
        val anyPrice = compose(combination.groups.mapNotNull { piece(it, it.items) }, centerCategory, command.size, command.categories)
        val samePrice = compose(
            samePriceCombination?.groups?.mapNotNull { piece(it, it.samePriceItems) }.orEmpty(),
            centerCategory, command.size, anyPrice.pieces.map { it.category },
        )
        return roomSet(command, center, centers, anyPrice, pricedCenter, samePrice, combination)
    }

    private fun roomSet(
        command: RecommendRoomSetCommand,
        center: RecommendedItem,
        centers: List<RecommendedItem>,
        anyPrice: SetComposition<SetPiece>,
        pricedCenter: RecommendedItem?,
        samePrice: SetComposition<SetPiece>,
        combination: Recommendation,
    ) = RoomSet(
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

    /** wanted 가 있으면 그 품목만 그 순서대로 (빈 목록이면 중심 가구만), 없으면 세트 크기만큼 규칙대로 */
    private fun compose(pieces: List<SetPiece>, center: Category, size: Int, wanted: List<Category>?): SetComposition<SetPiece> {
        if (wanted != null && wanted.isEmpty()) return SetComposition(emptyList(), emptyList())
        return RoomSetPolicy.composeSet(
            pieces, center, size, wanted,
            category = { it.category },
            scope = { it.pick.product.scope },
            score = { it.pick.breakdown.total() },
        )
    }

    /** 품목 줄의 1위가 세트에 들어가고 나머지는 대신 고를 후보. 줄이 비면 그 품목은 세트에서 뺀다 */
    private fun piece(group: CategoryRecommendation, row: List<RecommendedItem>): SetPiece? {
        val pick = row.firstOrNull() ?: return null
        return SetPiece(group.category, pick, row.drop(1))
    }

    companion object {
        /** 같은 가격대 세트의 중심을 찾을 때 볼 순위 범위 (가구의 절반쯤은 원본에 가격이 없다) */
        const val CENTER_POOL = 20

        /** 추구미 가구와 닮은 상품을 볼 범위 (같은 가격대 줄은 이 안에서 거른다) */
        const val SIMILAR_POOL = 20
    }
}
