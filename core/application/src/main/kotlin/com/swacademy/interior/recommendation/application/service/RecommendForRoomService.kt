package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RoomRecommendation
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.ReviewerAccountRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.AudiencePolicy
import com.swacademy.interior.recommendation.domain.RankingPolicy
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.ScoringStrategy
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class RecommendForRoomService(
    private val productRepository: ProductRepository,
    private val roomContextPort: RoomContextPort,
    private val imageSimilarityPort: ImageSimilarityPort,
    private val scoringStrategy: ScoringStrategy,
    memberLikes: MemberLikesPort,
    personalTaste: PersonalTastePort,
    /** 시연 회원(학습 데이터 리뷰어)이면 학습된 사용자 벡터로 순서를 다듬는다. 없으면 담은 상품만 */
    reviewerAccounts: ReviewerAccountRepository? = null,
) : RecommendForRoomUseCase {

    private val tasteReorder = TasteReorder(memberLikes, personalTaste, reviewerAccounts)

    override fun recommend(command: RecommendForRoomCommand): RoomRecommendation {
        val room = roomContextPort.findCompleted(command.analysisId)
            ?.followingMoodFor(command.fromMood)
            ?: throw RecommendationException.RoomNotReady(command.analysisId)

        val candidates = productRepository.findRecommendableByCategory(command.category)
            .filter { AudiencePolicy.allows(command.roomFor, it) }
        val hiddenGems = RankingPolicy.hiddenGemsAmong(candidates)

        // 공간 사진 벡터가 있으면 상품 사진과의 유사도를 카테고리 안에서 0~1로 정규화해서 쓴다
        val roomImage = room.imageEmbedding
            ?.let { imageSimilarityPort.similaritiesTo(it, candidates.map { c -> c.id }) }
            ?.let(RankingPolicy::normalizeImageSimilarity)
            .orEmpty()

        val taste = tasteReorder.forMember(command.memberId)
        val ranked = candidates
            .map { it to AudiencePolicy.adjust(command.roomFor, it, scoringStrategy.scoreForRoom(it, room, roomImage[it.id] ?: 0.0)) }
            .sortedWith(RankingPolicy.byCompatibility)
            .let(taste::apply)

        val row = RankingPolicy.composeRow(ranked, command.limit, hiddenGems, score = { it.second.total() }) { it.first }
        val badges = RankingPolicy.hiddenGemBadges(row.map { it.first }, hiddenGems)
        val items = row.map { (product, breakdown) -> RecommendedItem(product, breakdown, product.id in badges) }

        return RoomRecommendation(command.analysisId, command.category, items, taste.versionOf(scoringStrategy.version))
    }
}
