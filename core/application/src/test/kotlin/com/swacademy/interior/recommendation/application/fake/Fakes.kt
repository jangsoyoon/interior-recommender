package com.swacademy.interior.recommendation.application.fake

import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.RoomContextPort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RoomContext

class FakeProductRepository : ProductRepository {
    private val store = linkedMapOf<ProductId, Product>()

    fun save(vararg products: Product) = products.forEach { store[it.id] = it }

    override fun findById(id: ProductId): Product? = store[id]

    override fun findRecommendableByCategory(category: Category): List<Product> =
        store.values.filter { it.belongsTo(category) }
}

class FakeComplementCategoryRepository(
    private val table: Map<Category, List<Category>>,
) : ComplementCategoryRepository {
    override fun targetsOf(anchorCategory: Category): List<Category> = table[anchorCategory].orEmpty()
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
