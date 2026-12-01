package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.CategoryRecommendation
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.RankingPolicy
import com.swacademy.interior.recommendation.domain.Recommendation
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.ScoringStrategy
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class RecommendCompatibleItemsService(
    private val productRepository: ProductRepository,
    private val complementCategoryRepository: ComplementCategoryRepository,
    private val imageSimilarityPort: ImageSimilarityPort,
    private val roomContextPort: RoomContextPort,
    private val scoringStrategy: ScoringStrategy,
) : RecommendCompatibleItemsUseCase {

    override fun recommend(command: RecommendCommand): Recommendation {
        val anchor = productRepository.findById(command.anchorId)
            ?: throw RecommendationException.ProductNotFound(command.anchorId)

        val targets = complementCategoryRepository.targetsOf(anchor.category)
            .filterNot { it == anchor.category }
        if (targets.isEmpty()) throw RecommendationException.NoComplementCategory(anchor.category)

        // 분석이 아직 안 끝났으면 공간 없이 추천하고, 응답에 반영 여부를 표시한다
        val room = command.analysisId?.let { roomContextPort.findCompleted(it) }

        val groups = targets.mapNotNull { recommendWithin(anchor, it, command.topN, room) }
        return Recommendation(anchor, groups, roomApplied = room != null, modelVersion = scoringStrategy.version)
    }

    /** 카테고리 하나 안에서: 후보 → 이미지 유사도 정규화 → 어울림 점수(+ 공간) → 정렬 → 상위 topN */
    private fun recommendWithin(anchor: Product, category: Category, topN: Int, room: RoomContext?): CategoryRecommendation? {
        val candidates = productRepository.findRecommendableByCategory(category)
            .filterNot { it.id == anchor.id }
        if (candidates.isEmpty()) return null

        val imageSimilarity = RankingPolicy.normalizeImageSimilarity(
            imageSimilarityPort.similarities(anchor.id, candidates.map { it.id })
        )
        val hiddenGems = RankingPolicy.hiddenGemsAmong(candidates)

        val ranked = candidates
            .map { it to scoringStrategy.score(anchor, it, imageSimilarity[it.id] ?: 0.0, room) }
            .sortedWith(RankingPolicy.byCompatibility)

        // 같은 브랜드의 거의 같은 시리즈가 줄을 독차지하지 않게 브랜드당 최대 2개
        val items = RankingPolicy.diversifyByBrand(ranked, topN) { it.first }
            .map { (product, breakdown) -> RecommendedItem(product, breakdown, product.id in hiddenGems) }

        return CategoryRecommendation(category, items)
    }
}
