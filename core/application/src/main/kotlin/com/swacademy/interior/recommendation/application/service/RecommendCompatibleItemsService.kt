package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.AudiencePolicy
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.CategoryRecommendation
import com.swacademy.interior.recommendation.domain.PairModelKind
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.PieceSource
import com.swacademy.interior.recommendation.domain.RankingPolicy
import com.swacademy.interior.recommendation.domain.Recommendation
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.ScoreBreakdown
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

        // 품목을 직접 정했으면 그 품목만 (짝 목록에 없어도). 비어 있으면 기준 상품만 있는 세트라 줄이 없다
        val targets = (command.targetCategories ?: complementCategoryRepository.targetsOf(anchor.category))
            .filterNot { it == anchor.category }
        if (command.targetCategories == null && targets.isEmpty()) throw RecommendationException.NoComplementCategory(anchor.category)

        // 분석이 아직 안 끝났으면 공간 없이 추천하고, 응답에 반영 여부를 표시한다
        val room = command.analysisId?.let { roomContextPort.findCompleted(it)?.followingMoodFor(command.fromMood) }

        val taste = tasteReorder.forMember(command.memberId)
        val pairModels = sortedSetOf<String>()
        val groups = targets.mapNotNull { recommendWithin(anchor, it, command, room, taste, pairModels) }
        // 규칙 버전 + (쓴 경우) 어울림 모델 버전 + 취향 모델 버전. 행동 기록에 남아 버전별 성과를 나눠 볼 수 있다
        val rules = if (pairModels.isEmpty()) scoringStrategy.version
        else "${scoringStrategy.version}+pair-${pairModels.joinToString(",")}"
        return Recommendation(anchor, groups, roomApplied = room != null, modelVersion = taste.versionOf(rules))
    }

    /** 공간에 이 품목의 추구미 가구(잘라낸 사진 벡터 포함)가 있으면 그 사진과 후보 사진의 유사도 (품목 안 0~1) */
    private fun moodPieceSimilarity(room: RoomContext?, category: Category, candidates: List<Product>): Map<ProductId, Double> {
        val piece = room?.pieceOf(category)?.takeIf { it.source == PieceSource.MOOD } ?: return emptyMap()
        val vector = piece.image ?: return emptyMap()
        return RankingPolicy.normalizeImageSimilarity(imageSimilarityPort.similaritiesTo(vector, candidates.map { it.id }))
    }

    /** 학습 모델 어울림 (후보 품목 안 0~1, 벡터 없는 후보는 중립)과 벡터 종류. 쓰지 않는 기준 상품·품목이면 빈 맵 */
    private fun pairSimilarity(anchor: Product, candidates: List<Product>, usedModels: MutableSet<String>): PairSignal {
        if (!scoringStrategy.usesPairModel(anchor) || !personalTaste.isEnabled()) return PairSignal.NONE
        val ids = candidates.map { it.id }
        val result = personalTaste.pairScores(anchor.id, ids)
        if (result.isEmpty()) return PairSignal.NONE
        val normalized = RankingPolicy.normalizePairSimilarity(result.scores, ids)
        if (normalized.isNotEmpty()) usedModels += result.modelVersions
        return PairSignal(normalized, result.pairKind)
    }

    private class PairSignal(val similarity: Map<ProductId, Double>, val kind: PairModelKind) {
        companion object {
            val NONE = PairSignal(emptyMap(), PairModelKind.LEARNED)
        }
    }

    /**
     * 카테고리 하나 안에서: 후보 → 이미지 유사도 정규화 → 어울림 점수(+ 공간, + 다이닝이면 학습 모델 어울림) → 정렬 → 취향으로 다듬기 → 상위 topN.
     * 같은 순위에서 기준 상품과 같은 가격대만 남긴 줄도 같이 만든다 (가격과 상관없는 조합 / 비슷한 급의 조합)
     */
    private fun recommendWithin(
        anchor: Product,
        category: Category,
        command: RecommendCommand,
        room: RoomContext?,
        taste: TasteReorder.Session,
        pairModels: MutableSet<String>,
    ): CategoryRecommendation? {
        val topN = command.topN
        val candidates = productRepository.findRecommendableByCategory(category)
            .filterNot { it.id == anchor.id }
            .filter { AudiencePolicy.allows(command.roomFor, it) }
        if (candidates.isEmpty()) return null

        val imageSimilarity = RankingPolicy.normalizeImageSimilarity(
            imageSimilarityPort.similarities(anchor.id, candidates.map { it.id })
        )
        val hiddenGems = RankingPolicy.hiddenGemsAmong(candidates)
        val pair = pairSimilarity(anchor, candidates, pairModels)
        val moodSimilarity = moodPieceSimilarity(room, category, candidates)

        val ranked = candidates
            .map { candidate ->
                val scored = scoringStrategy.score(anchor, candidate, imageSimilarity[candidate.id] ?: 0.0, room, pair.similarity[candidate.id], pair.kind)
                val breakdown = scoringStrategy.scoreMoodPiece(moodSimilarity[candidate.id] ?: 0.0)?.let(scored::with) ?: scored
                candidate to AudiencePolicy.adjust(command.roomFor, candidate, breakdown)
            }
            .sortedWith(RankingPolicy.byCompatibility)
            .let(taste::apply)

        // 줄 구성: 같은 상품 변형은 하나만, 같은 브랜드 최대 2개, 숨은 상품 최대 2개(90% 여유)
        fun compose(pool: List<Pair<Product, ScoreBreakdown>>): List<RecommendedItem> {
            val row = RankingPolicy.composeRow(pool, topN, hiddenGems, score = { it.second.total() }) { it.first }
            val badges = RankingPolicy.hiddenGemBadges(row.map { it.first }, hiddenGems)
            return row.map { (product, breakdown) -> RecommendedItem(product, breakdown, product.id in badges) }
        }

        val samePrice = if (anchor.attributes.priceTier == null) emptyList()
        else compose(ranked.filter { (candidate, _) -> anchor.isInSamePriceTierAs(candidate) })

        return CategoryRecommendation(category, compose(ranked), samePrice)
    }
}
