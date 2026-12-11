package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToProductUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SimilarProducts
import com.swacademy.interior.recommendation.application.port.`in`.SimilarToProductCommand
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.AudiencePolicy
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RankingPolicy
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RecommendedItem
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.RoomPiece
import com.swacademy.interior.recommendation.domain.ScoringStrategy
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * "+ 비슷한 상품"은 사진 인식·검색이다. 회원 취향이나 학습 모델은 쓰지 않는다.
 * 비슷한 상품 평가 (2026-12-04): 사진만 0.842 / 0.707 로 가장 좋았고, SPiKE 를 더해도 나아지지 않았다.
 */
@Service
@Transactional(readOnly = true)
class FindSimilarProductsService(
    private val productRepository: ProductRepository,
    private val imageSimilarityPort: ImageSimilarityPort,
    private val scoringStrategy: ScoringStrategy,
) : FindSimilarProductsUseCase, FindSimilarToProductUseCase {

    /** 같은 품목 후보 → 잘라낸 사진과의 유사도(품목 안 0~1) + 색·마감·소재(작게) → 정렬 → 줄 구성 */
    override fun findSimilar(command: FindSimilarCommand): SimilarProducts {
        val piece = command.piece
        val candidates = candidatesIn(piece, command.roomFor)
        val image = command.pieceImage
            ?.let { imageSimilarityPort.similaritiesTo(it, candidates.map { c -> c.id }) }
            ?.let(RankingPolicy::normalizeImageSimilarity)
            .orEmpty()
        // 기준 상품 추천과 구분되게 "piece" 를 붙인다 (행동 기록에서 + 버튼 성과를 따로 본다)
        return rank(piece, candidates, image, command.limit, "piece", command.currentRoom)
    }

    /**
     * 상품 사진끼리의 유사도 + 그 상품의 색·마감·소재. "+ 비슷한 상품"과 같은 순위 규칙을 쓴다.
     *
     * 추천 후보(속성이 갖춰진 상품)가 모자라면 같은 품목의 나머지 상품으로 채운다 (상세 화면은 둘러보기라 넓게).
     * 새로 들어온 상품(조달청 등)처럼 사진 벡터도 속성도 없어 비교할 근거가 없으면 가격이 가까운 순으로 보여 준다
     */
    override fun similarTo(command: SimilarToProductCommand): SimilarProducts {
        val anchor = productRepository.findById(ProductId(command.itemId))
            ?: throw RecommendationException.ProductNotFound(ProductId(command.itemId))
        val a = anchor.attributes
        val piece = RoomPiece(anchor.category, a.colors.map { it.base }.toSet(), a.finishes, a.materials)
        val recommendable = candidatesIn(piece, command.roomFor)
        val candidates = (if (recommendable.size > command.limit) recommendable else recommendable + sameCategory(anchor, command.roomFor))
            .distinctBy { it.id }
            .filter { it.id != anchor.id }
        val image = imageSimilarityPort.similarities(anchor.id, candidates.map { it.id })
            .let(RankingPolicy::normalizeImageSimilarity)
        val noSignal = image.isEmpty() && piece.colors.isEmpty() && piece.finishes.isEmpty() && piece.materials.isEmpty()
        if (noSignal) return byPrice(anchor, piece, candidates, command.limit)
        return rank(piece, candidates, image, command.limit, "similar")
    }

    /** 추천 후보가 아닌 상품까지 같은 품목에서 (인기 순 앞쪽 FALLBACK_POOL 개) */
    private fun sameCategory(anchor: Product, roomFor: Audience?): List<Product> =
        productRepository.searchByKeyword(null, listOf(anchor.category), FALLBACK_POOL)
            .filter { roomFor == null || AudiencePolicy.allows(roomFor, it) }

    /** 비교할 근거가 가격뿐일 때: 기준 상품과 가격 비율이 가까운 순 (가격이 없으면 뒤로, 같으면 인기 순) */
    private fun byPrice(anchor: Product, piece: RoomPiece, candidates: List<Product>, limit: Int): SimilarProducts {
        val base = anchor.price?.krw?.toDouble()
        val ordered = candidates.sortedWith(
            compareBy<Product> { c ->
                val p = c.price?.krw?.toDouble()
                if (base == null || p == null || base <= 0 || p <= 0) Double.MAX_VALUE else kotlin.math.abs(kotlin.math.ln(p / base))
            }.thenByDescending { it.popularity() }.thenBy { it.id.value }
        )
        val items = ordered.take(limit).map { RecommendedItem(it, scoringStrategy.scoreForPiece(it, piece, 0.0), false) }
        return SimilarProducts(piece.category, items, "${scoringStrategy.version}+similar-price")
    }

    companion object {
        /**
         * 추천 후보가 모자랄 때 같은 품목에서 더 볼 상품 수. 조달청 상품은 인기 정보가 없어 앞쪽만 보면 사실상 아무거나라,
         * 사진 벡터로 품목 전체를 비교하도록 넉넉히 둔다 (가장 큰 조달청 품목 책상이 약 4천 개)
         */
        const val FALLBACK_POOL = 4_000
    }

    private fun candidatesIn(piece: RoomPiece, roomFor: Audience?): List<Product> =
        productRepository.findRecommendableByCategory(piece.category)
            .filter { roomFor == null || AudiencePolicy.allows(roomFor, it) }

    private fun rank(
        piece: RoomPiece,
        candidates: List<Product>,
        image: Map<ProductId, Double>,
        limit: Int,
        tag: String,
        currentRoom: RoomContext? = null,
    ): SimilarProducts {
        val hiddenGems = RankingPolicy.hiddenGemsAmong(candidates)
        val ranked = candidates
            .map { candidate ->
                val similar = scoringStrategy.scoreForPiece(candidate, piece, image[candidate.id] ?: 0.0)
                val fit = currentRoom?.let { scoringStrategy.currentRoomFit(candidate, it) }
                candidate to (fit?.let(similar::with) ?: similar)
            }
            .sortedWith(RankingPolicy.byCompatibility)
        val row = RankingPolicy.composeRow(ranked, limit, hiddenGems, score = { it.second.total() }) { it.first }
        val badges = RankingPolicy.hiddenGemBadges(row.map { it.first }, hiddenGems)
        val items = row.map { (product, breakdown) -> RecommendedItem(product, breakdown, product.id in badges) }
        return SimilarProducts(piece.category, items, "${scoringStrategy.version}+$tag")
    }
}
