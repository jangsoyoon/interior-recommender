package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.BeddingColorSuggestion
import com.swacademy.interior.recommendation.application.port.`in`.ColorPick
import com.swacademy.interior.recommendation.application.port.`in`.SuggestBeddingColorsCommand
import com.swacademy.interior.recommendation.application.port.`in`.SuggestBeddingColorsUseCase
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.BeddingColorPolicy
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.RankingPolicy
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.ScoreBreakdown
import com.swacademy.interior.recommendation.domain.ScoringStrategy
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class SuggestBeddingColorsService(
    private val productRepository: ProductRepository,
    private val roomContextPort: RoomContextPort,
    private val imageSimilarityPort: ImageSimilarityPort,
    private val scoringStrategy: ScoringStrategy,
) : SuggestBeddingColorsUseCase {

    override fun suggest(command: SuggestBeddingColorsCommand): BeddingColorSuggestion {
        val room = roomContextPort.findCompleted(command.analysisId)
            ?: throw RecommendationException.RoomNotReady(command.analysisId)

        val candidates = command.categories.flatMap { productRepository.findRecommendableByCategory(it) }
        val hiddenGems = RankingPolicy.hiddenGemsAmong(candidates)
        val roomImage = room.imageEmbedding
            ?.let { imageSimilarityPort.similaritiesTo(it, candidates.map { c -> c.id }) }
            ?.let(RankingPolicy::normalizeImageSimilarity)
            .orEmpty()
        val scored = candidates.associateWith { scoringStrategy.scoreForRoom(it, room, roomImage[it.id] ?: 0.0) }

        val picks = BeddingColorPolicy.suggest(room).map { suggestion ->
            // 그 색이 들어간 상품만, 단색(그 색 비중이 큰) 상품을 먼저, 같으면 공간 어울림 점수 순
            val ranked = scored.entries
                .map { (product, breakdown) -> product to breakdown }
                .filter { (product, _) -> product.attributes.shareOfBaseColor(suggestion.color) > 0.0 }
                .sortedWith(byColorShare(suggestion.color).then(RankingPolicy.byCompatibility))
            val row = RankingPolicy.composeRow(ranked, command.limitPerColor, hiddenGems, score = { it.second.total() }) { it.first }
            val badges = RankingPolicy.hiddenGemBadges(row.map { it.first }, hiddenGems)
            val items = row.map { (product, breakdown) -> RecommendedItem(product, breakdown, product.id in badges) }
            ColorPick(suggestion, items)
        }
        return BeddingColorSuggestion(command.analysisId, picks, scoringStrategy.version)
    }

    private fun byColorShare(color: String): Comparator<Pair<Product, ScoreBreakdown>> =
        compareByDescending { it.first.attributes.shareOfBaseColor(color) }
}
