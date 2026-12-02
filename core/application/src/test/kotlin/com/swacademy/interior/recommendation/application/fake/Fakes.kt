package com.swacademy.interior.recommendation.application.fake

import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.InteractionEventRepository
import com.swacademy.interior.recommendation.application.port.out.LearnedSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RoomContext

class FakeProductRepository : ProductRepository {
    private val store = linkedMapOf<ProductId, Product>()

    fun save(vararg products: Product) = products.forEach { store[it.id] = it }

    override fun findById(id: ProductId): Product? = store[id]

    override fun findAllByIds(ids: Collection<ProductId>): List<Product> = ids.mapNotNull { store[it] }

    override fun findRecommendableByCategory(category: Category): List<Product> =
        store.values.filter { it.belongsTo(category) }

    override fun searchByKeyword(keyword: String?, category: Category?, limit: Int): List<Product> =
        store.values
            .filter { category == null || it.belongsTo(category) }
            .filter { keyword == null || it.matchesKeyword(keyword) }
            .sortedByDescending { it.reviewCount }
            .take(limit)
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

/** 학습 모델 파일. load() 전에는 꺼진 상태 (파일 없음). calls 로 실제 계산 여부를 확인한다 */
class FakeLearnedSimilarityPort : LearnedSimilarityPort {
    private var version: String? = null
    private var sims: Map<Pair<ProductId, ProductId>, Double> = emptyMap()
    var calls = 0
        private set

    fun load(version: String, sims: Map<Pair<Product, Product>, Double>) {
        this.version = version
        this.sims = sims.mapKeys { (pair, _) -> pair.first.id to pair.second.id }
    }

    override fun modelVersion(): String? = version

    override fun similarities(anchorId: ProductId, candidateIds: List<ProductId>): Map<ProductId, Double> {
        calls++
        return candidateIds.mapNotNull { id -> sims[anchorId to id]?.let { id to it } }.toMap()
    }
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
