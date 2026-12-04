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
    personalTaste: PersonalTastePort,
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
        val groups = targets.mapNotNull { recommendWithin(anchor, it, command.topN, room, taste) }
        // 규칙 버전 + (적용했으면) 취향 모델 버전. 행동 기록에 남아 버전별 성과를 나눠 볼 수 있다
        return Recommendation(anchor, groups, roomApplied = room != null, modelVersion = taste.versionOf(scoringStrategy.version))
    }

    /** 카테고리 하나 안에서: 후보 → 이미지 유사도 정규화 → 어울림 점수(+ 공간) → 정렬 → 취향으로 다듬기 → 상위 topN */
    private fun recommendWithin(
        anchor: Product,
        category: Category,
        topN: Int,
        room: RoomContext?,
        taste: TasteReorder.Session,
    ): CategoryRecommendation? {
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
            .let(taste::apply)

        // 줄 구성: 같은 상품 변형은 하나만, 같은 브랜드 최대 2개, 숨은 상품 최대 2개(90% 여유)
        val row = RankingPolicy.composeRow(ranked, topN, hiddenGems, score = { it.second.total() }) { it.first }
        val badges = RankingPolicy.hiddenGemBadges(row.map { it.first }, hiddenGems)
        val items = row.map { (product, breakdown) -> RecommendedItem(product, breakdown, product.id in badges) }

        return CategoryRecommendation(category, items)
    }
}
