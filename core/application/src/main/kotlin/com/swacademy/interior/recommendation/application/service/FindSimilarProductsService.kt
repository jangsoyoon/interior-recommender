package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SimilarProducts
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.RankingPolicy
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.ScoringStrategy
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class FindSimilarProductsService(
    private val productRepository: ProductRepository,
    private val imageSimilarityPort: ImageSimilarityPort,
    private val scoringStrategy: ScoringStrategy,
    memberLikes: MemberLikesPort,
    personalTaste: PersonalTastePort,
) : FindSimilarProductsUseCase {

    private val tasteReorder = TasteReorder(memberLikes, personalTaste)

    /** 같은 품목 후보 → 잘라낸 사진과의 유사도(품목 안 0~1) + 색·마감·소재 → 정렬 → 취향으로 다듬기 → 줄 구성 */
    override fun findSimilar(command: FindSimilarCommand): SimilarProducts {
        val piece = command.piece
        val candidates = productRepository.findRecommendableByCategory(piece.category)
        val hiddenGems = RankingPolicy.hiddenGemsAmong(candidates)

        val image = command.pieceImage
            ?.let { imageSimilarityPort.similaritiesTo(it, candidates.map { c -> c.id }) }
            ?.let(RankingPolicy::normalizeImageSimilarity)
            .orEmpty()

        val taste = tasteReorder.forMember(command.memberId)
        val ranked = candidates
            .map { it to scoringStrategy.scoreForPiece(it, piece, image[it.id] ?: 0.0) }
            .sortedWith(RankingPolicy.byCompatibility)
            .let(taste::apply)

        val row = RankingPolicy.composeRow(ranked, command.limit, hiddenGems, score = { it.second.total() }) { it.first }
        val badges = RankingPolicy.hiddenGemBadges(row.map { it.first }, hiddenGems)
        val items = row.map { (product, breakdown) -> RecommendedItem(product, breakdown, product.id in badges) }

        // 기준 상품 추천과 구분되게 "piece" 를 붙인다 (행동 기록에서 + 버튼 성과를 따로 본다)
        val version = taste.versionOf("${scoringStrategy.version}+piece")
        return SimilarProducts(piece.category, items, version)
    }
}
