package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.CategoryRecommendation
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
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
    memberLikes: MemberLikesPort,
    private val personalTaste: PersonalTastePort,
) : RecommendCompatibleItemsUseCase {

    private val tasteReorder = TasteReorder(memberLikes, personalTaste)

    override fun recommend(command: RecommendCommand): Recommendation {
        val anchor = productRepository.findById(command.anchorId)
            ?: throw RecommendationException.ProductNotFound(command.anchorId)

        val targets = complementCategoryRepository.targetsOf(anchor.category)
            .filterNot { it == anchor.category }
        if (targets.isEmpty()) throw RecommendationException.NoComplementCategory(anchor.category)

        // 분석이 아직 안 끝났으면 공간 없이 추천하고, 응답에 반영 여부를 표시한다
        val room = command.analysisId?.let { roomContextPort.findCompleted(it) }

        val taste = tasteReorder.forMember(command.memberId)
        val pairModels = sortedSetOf<String>()
        val groups = targets.mapNotNull { recommendWithin(anchor, it, command.topN, room, taste, pairModels) }
        // 규칙 버전 + (쓴 경우) 어울림 모델 버전 + 취향 모델 버전. 행동 기록에 남아 버전별 성과를 나눠 볼 수 있다
        val rules = if (pairModels.isEmpty()) scoringStrategy.version
        else "${scoringStrategy.version}+pair-${pairModels.joinToString(",")}"
        return Recommendation(anchor, groups, roomApplied = room != null, modelVersion = taste.versionOf(rules))
    }

    /** 학습 모델 어울림 (후보 품목 안 0~1, 벡터 없는 후보는 중립). 쓰지 않는 기준 상품·품목이면 빈 맵 */
    private fun pairSimilarity(anchor: Product, candidates: List<Product>, usedModels: MutableSet<String>): Map<ProductId, Double> {
        if (!scoringStrategy.usesPairModel(anchor) || !personalTaste.isEnabled()) return emptyMap()
        val ids = candidates.map { it.id }
        val result = personalTaste.pairScores(anchor.id, ids)
        if (result.isEmpty()) return emptyMap()
        val normalized = RankingPolicy.normalizePairSimilarity(result.scores, ids)
        if (normalized.isNotEmpty()) usedModels += result.modelVersions
        return normalized
    }

    /** 카테고리 하나 안에서: 후보 → 이미지 유사도 정규화 → 어울림 점수(+ 공간, + 다이닝이면 학습 모델 어울림) → 정렬 → 취향으로 다듬기 → 상위 topN */
    private fun recommendWithin(
        anchor: Product,
        category: Category,
        topN: Int,
        room: RoomContext?,
        taste: TasteReorder.Session,
        pairModels: MutableSet<String>,
    ): CategoryRecommendation? {
        val candidates = productRepository.findRecommendableByCategory(category)
            .filterNot { it.id == anchor.id }
        if (candidates.isEmpty()) return null

        val imageSimilarity = RankingPolicy.normalizeImageSimilarity(
            imageSimilarityPort.similarities(anchor.id, candidates.map { it.id })
        )
        val hiddenGems = RankingPolicy.hiddenGemsAmong(candidates)
        val pair = pairSimilarity(anchor, candidates, pairModels)

        val ranked = candidates
            .map { it to scoringStrategy.score(anchor, it, imageSimilarity[it.id] ?: 0.0, room, pair[it.id]) }
            .sortedWith(RankingPolicy.byCompatibility)
            .let(taste::apply)

        // 줄 구성: 같은 상품 변형은 하나만, 같은 브랜드 최대 2개, 숨은 상품 최대 2개(90% 여유)
        val row = RankingPolicy.composeRow(ranked, topN, hiddenGems, score = { it.second.total() }) { it.first }
        val badges = RankingPolicy.hiddenGemBadges(row.map { it.first }, hiddenGems)
        val items = row.map { (product, breakdown) -> RecommendedItem(product, breakdown, product.id in badges) }

        return CategoryRecommendation(category, items)
    }
}
