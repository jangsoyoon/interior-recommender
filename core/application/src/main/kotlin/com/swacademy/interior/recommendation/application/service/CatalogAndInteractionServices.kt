package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.CountProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ExportDayQuery
import com.swacademy.interior.recommendation.application.port.`in`.ExportInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecordInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.InteractionEventRepository
import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.ReviewerAccountRepository
import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class CatalogQueryService(
    private val productRepository: ProductRepository,
    private val complementCategoryRepository: ComplementCategoryRepository,
    memberLikes: MemberLikesPort = MemberLikesPort { _, _ -> emptyList() },
    personalTaste: PersonalTastePort? = null,
    reviewerAccounts: ReviewerAccountRepository? = null,
) : BrowseCatalogUseCase, CountProductsUseCase {

    private val memberTaste = personalTaste?.let { MemberTaste(memberLikes, it, reviewerAccounts) }

    /**
     * 인기·가격순은 저장소가 정렬한다.
     * 추천순: 조건에 맞는 인기 상위 RECOMMEND_POOL 개를 회원 취향(학습 모델)으로 다시 줄 세운다
     *   점수 = (1 − TASTE_WEIGHT) × 인기 순위(0~1) + TASTE_WEIGHT × 취향(0~1), 취향 벡터가 없는 상품은 취향 평균.
     *   그 너머(더 보기를 많이 누른 경우)는 인기순으로 잇는다. 취향이 없으면 처음부터 인기순
     */
    override fun search(query: SearchProductsQuery): List<Product> {
        val keyword = query.keyword?.trim()?.takeIf { it.isNotEmpty() }
        val brand = query.brand?.trim()?.takeIf { it.isNotEmpty() }
        val tag = query.tag?.trim()?.takeIf { it.isNotEmpty() }
        fun fromStore(limit: Int, offset: Int, order: CatalogSort) =
            productRepository.searchByKeyword(keyword, query.categories, limit, offset, query.price, order, brand, tag)

        if (query.sort != CatalogSort.RECOMMENDED) return fromStore(query.limit, query.offset, query.sort)
        val source = memberTaste?.of(query.memberId)
        if (source == null || source.isEmpty()) return fromStore(query.limit, query.offset, CatalogSort.POPULAR)
        if (query.offset >= RECOMMEND_POOL) return fromStore(query.limit, query.offset, CatalogSort.POPULAR)

        val pool = fromStore(RECOMMEND_POOL, 0, CatalogSort.POPULAR)
        val taste = source.scores(pool.map { it.id })
        if (taste.isEmpty()) return pool.drop(query.offset).take(query.limit)

        val lo = taste.scores.values.min()
        val hi = taste.scores.values.max()
        val scaled = taste.scores.mapValues { (_, v) -> if (hi > lo) (v - lo) / (hi - lo) else 0.0 }
        val neutral = scaled.values.average()
        val last = (pool.size - 1).coerceAtLeast(1)
        val ranked = pool.withIndex()
            .sortedByDescending { (i, p) -> (1 - TASTE_WEIGHT) * (1.0 - i.toDouble() / last) + TASTE_WEIGHT * (scaled[p.id] ?: neutral) }
            .map { it.value }
        val page = ranked.drop(query.offset).take(query.limit)
        // 추천 풀이 이 쪽을 다 채우지 못하면 인기순으로 이어 붙인다 (겹치지 않게)
        if (page.size == query.limit || pool.size < RECOMMEND_POOL) return page
        val shown = ranked.map { it.id }.toSet()
        return page + fromStore(query.limit * 2, RECOMMEND_POOL, CatalogSort.POPULAR).filter { it.id !in shown }.take(query.limit - page.size)
    }

    override fun count(query: SearchProductsQuery): Long =
        productRepository.countByKeyword(
            keyword = query.keyword?.trim()?.takeIf { it.isNotEmpty() },
            categories = query.categories,
            price = query.price,
            brand = query.brand?.trim()?.takeIf { it.isNotEmpty() },
            tag = query.tag?.trim()?.takeIf { it.isNotEmpty() },
        )

    override fun anchorCategories(): List<Category> = complementCategoryRepository.anchorCategories()

    override fun product(id: ProductId): Product =
        productRepository.findById(id) ?: throw RecommendationException.ProductNotFound(id)

    companion object {
        /** 추천순으로 다시 줄 세우는 인기 상위 상품 수 (쪽 넘김 몇 번 분량) */
        const val RECOMMEND_POOL = 300
        /** 추천순에서 취향 비중. 방 추천 순서 다듬기(PersonalRanking 0.3)보다 크게: 여기는 어울림 규칙 없이 고르는 목록이다 */
        const val TASTE_WEIGHT = 0.6
    }
}

@Service
@Transactional
class InteractionService(
    private val repository: InteractionEventRepository,
) : RecordInteractionsUseCase, ExportInteractionsUseCase {

    override fun record(events: List<InteractionEvent>): Int {
        if (events.isEmpty()) return 0
        require(events.size <= MAX_BATCH) { "한 번에 ${MAX_BATCH}개까지 보낼 수 있습니다" }
        // 같은 요청 안의 중복 eventId는 한 번만
        return repository.appendAll(events.distinctBy { it.eventId })
    }

    @Transactional(readOnly = true)
    override fun exportDay(query: ExportDayQuery): List<InteractionEvent> =
        repository.findOccurredBetween(query.from(), query.to())

    companion object {
        const val MAX_BATCH = 200
    }
}
