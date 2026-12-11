package com.swacademy.interior.recommendation.application.fake

import com.swacademy.interior.recommendation.domain.ReviewerModel
import com.swacademy.interior.recommendation.domain.PriceRange
import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.InteractionEventRepository
import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.application.port.out.TasteScores
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RoomContext

class FakeProductRepository : ProductRepository {
    private val store = linkedMapOf<ProductId, Product>()

    fun save(vararg products: Product) = products.forEach { store[it.id] = it }

    /** 카탈로그를 다시 적재해 상품이 빠진 경우 */
    fun delete(id: String) {
        store.remove(ProductId(id))
    }

    override fun findById(id: ProductId): Product? = store[id]

    override fun findAllByIds(ids: Collection<ProductId>): List<Product> = ids.mapNotNull { store[it] }

    override fun findRecommendableByCategory(category: Category): List<Product> =
        store.values.filter { it.belongsTo(category) }

    override fun searchByKeyword(
        keyword: String?,
        categories: Collection<Category>,
        limit: Int,
        offset: Int,
        price: PriceRange,
        order: CatalogSort,
        brand: String?,
        tag: String?,
    ): List<Product> =
        store.values
            .filter { brand == null || it.attributes.brand.equals(brand, ignoreCase = true) }
            .filter { tag == null || it.attributes.hasTag(tag) }
            .filter { categories.isEmpty() || it.category in categories }
            .filter { keyword == null || it.matchesKeyword(keyword) }
            .filter { price.contains(it.price?.krw?.toLong()) }
            .sortedWith(
                when (order) {
                    CatalogSort.PRICE_ASC -> compareBy<Product, Int?>(nullsLast()) { it.price?.krw }.thenBy { it.id.value }
                    CatalogSort.PRICE_DESC -> compareByDescending<Product, Int?>(nullsFirst()) { it.price?.krw }.thenBy { it.id.value }
                    else -> compareByDescending<Product> { it.reviewCount }.thenBy { it.id.value }
                }
            )
            .drop(offset)
            .take(limit)

    override fun countByKeyword(
        keyword: String?,
        categories: Collection<Category>,
        price: PriceRange,
        brand: String?,
        tag: String?,
    ): Long =
        searchByKeyword(keyword, categories, Int.MAX_VALUE, 0, price, CatalogSort.POPULAR, brand, tag).size.toLong()
}

class FakeComplementCategoryRepository(
    private val table: Map<Category, List<Category>>,
) : ComplementCategoryRepository {
    override fun targetsOf(anchorCategory: Category): List<Category> = table[anchorCategory].orEmpty()

    override fun anchorCategories(): List<Category> = table.keys.sortedBy { it.name }
}

class FakeInteractionEventRepository : InteractionEventRepository {
    val saved = linkedMapOf<String, InteractionEvent>()

    override fun appendAll(events: List<InteractionEvent>): Int =
        events.count { saved.putIfAbsent(it.eventId, it) == null }

    override fun findOccurredBetween(from: java.time.Instant, to: java.time.Instant): List<InteractionEvent> =
        saved.values.filter { !it.occurredAt.isBefore(from) && it.occurredAt.isBefore(to) }.sortedBy { it.occurredAt }
}

class FakeImageSimilarityPort : ImageSimilarityPort {
    private val sims = mutableMapOf<Pair<ProductId, ProductId>, Double>()

    fun register(anchor: Product, candidate: Product, similarity: Double) {
        sims[anchor.id to candidate.id] = similarity
    }

    /** 이미지 조건을 같게 두고 다른 성분만 비교하고 싶을 때 */
    fun sameSimilarityFor(anchor: Product, vararg candidates: Product, similarity: Double = 0.5) =
        candidates.forEach { register(anchor, it, similarity) }

    override fun similarities(anchorId: ProductId, candidateIds: List<ProductId>): Map<ProductId, Double> =
        candidateIds.mapNotNull { id -> sims[anchorId to id]?.let { id to it } }.toMap()

    private val vectorSims = mutableMapOf<ProductId, Double>()

    /** 공간 사진 벡터와 후보의 유사도를 미리 정해 둔다 (벡터 내용과 상관없이) */
    fun registerRoomSimilarity(candidate: Product, similarity: Double) {
        vectorSims[candidate.id] = similarity
    }

    override fun similaritiesTo(vector: FloatArray, candidateIds: List<ProductId>): Map<ProductId, Double> =
        candidateIds.mapNotNull { id -> vectorSims[id]?.let { id to it } }.toMap()
}

/**
 * 취향 모델 파일. load() 전에는 꺼진 상태 (파일 없음).
 * 실제 모델처럼 "저장한 상품 중 벡터가 있는 게 없으면 빈 결과". 점수는 후보마다 미리 정해 둔다
 */
class FakePersonalTastePort : PersonalTastePort {
    private var version: String? = null
    private var scores: Map<ProductId, Double> = emptyMap()
    var lastCandidates: List<ProductId> = emptyList()
        private set

    fun load(version: String, scores: Map<Product, Double>) {
        this.version = version
        this.scores = scores.mapKeys { it.key.id }
    }

    override fun isEnabled(): Boolean = version != null

    override fun tasteScores(likedIds: List<ProductId>, candidateIds: List<ProductId>): TasteScores {
        lastCandidates = candidateIds
        val v = version ?: return TasteScores.NONE
        if (likedIds.none { it in scores }) return TasteScores.NONE
        val found = candidateIds.mapNotNull { id -> scores[id]?.let { id to it } }.toMap()
        return if (found.isEmpty()) TasteScores.NONE else TasteScores(found, setOf(v))
    }

    private val pairs = mutableMapOf<ProductId, Map<ProductId, Double>>()

    /** 기준 상품 ↔ 후보 코사인을 미리 정해 둔다 (모델에 없는 후보는 빼고 넣는다) */
    fun pairs(version: String, anchor: Product, scores: Map<Product, Double>) {
        this.version = version
        pairs[anchor.id] = scores.mapKeys { it.key.id }
    }

    override fun pairScores(anchorId: ProductId, candidateIds: List<ProductId>): TasteScores {
        val v = version ?: return TasteScores.NONE
        val known = pairs[anchorId] ?: return TasteScores.NONE
        val found = candidateIds.mapNotNull { id -> known[id]?.let { id to it } }.toMap()
        return if (found.isEmpty()) TasteScores.NONE else TasteScores(found, setOf(v))
    }

    private val users = mutableMapOf<Pair<ReviewerModel, String>, Map<ProductId, Double>>()

    /** 학습된 사용자(시연 회원의 리뷰어) 벡터 점수를 미리 정해 둔다 */
    fun user(version: String, model: ReviewerModel, userId: String, scores: Map<Product, Double>) {
        this.version = version
        users[model to userId] = scores.mapKeys { it.key.id }
    }

    override fun userScores(model: ReviewerModel, userId: String, candidateIds: List<ProductId>): TasteScores {
        val v = version ?: return TasteScores.NONE
        val known = users[model to userId] ?: return TasteScores.NONE
        val found = candidateIds.mapNotNull { id -> known[id]?.let { id to it } }.toMap()
        return if (found.isEmpty()) TasteScores.NONE else TasteScores(found, setOf(v))
    }
}

/** 회원별 저장한 상품 (최근 순) */
class FakeMemberLikesPort : MemberLikesPort {
    private val likes = mutableMapOf<String, List<ProductId>>()

    fun liked(memberId: String, vararg products: Product) {
        likes[memberId] = products.map { it.id }
    }

    override fun recentlyLiked(memberId: String, limit: Int): List<ProductId> = likes[memberId].orEmpty().take(limit)
}

/** 분석 번호 → 공간 속성. 등록만 하고 완료 안 한 분석은 null */
class FakeRoomContextPort : RoomContextPort {
    private val completed = mutableMapOf<String, RoomContext>()
    private val pending = mutableSetOf<String>()

    fun completed(analysisId: String, room: RoomContext) {
        completed[analysisId] = room
    }

    fun pending(analysisId: String) {
        pending += analysisId
    }

    override fun findCompleted(analysisId: String): RoomContext? {
        completed[analysisId]?.let { return it }
        if (analysisId in pending) return null
        throw IllegalArgumentException("없는 분석: $analysisId")
    }
}
