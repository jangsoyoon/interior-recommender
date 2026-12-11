package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.Alternative
import com.swacademy.interior.recommendation.application.port.`in`.Alternatives
import com.swacademy.interior.recommendation.application.port.`in`.ProductSpecUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.ProductSpecRepository
import com.swacademy.interior.recommendation.domain.AlternativeDirection
import com.swacademy.interior.recommendation.domain.AlternativePolicy
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductSpec
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.SpecProduct
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class ProductSpecService(
    private val products: ProductRepository,
    private val specs: ProductSpecRepository,
) : ProductSpecUseCase {

    override fun specsOf(ids: Collection<ProductId>): Map<ProductId, ProductSpec> =
        specs.findAllByIds(ids.toSet()).associateBy { it.productId }

    override fun alternatives(base: ProductId, direction: AlternativeDirection, limit: Int): Alternatives {
        require(limit in 1..20) { "limit 은 1~20 사이여야 합니다" }
        val product = products.findById(base) ?: throw RecommendationException.ProductNotFound(base)
        val baseItem = SpecProduct(product, specs.findAllByIds(listOf(base)).firstOrNull())
        if (!AlternativePolicy.comparable(baseItem, direction)) {
            return Alternatives(product, baseItem.spec, direction, comparable = false, items = emptyList())
        }
        val candidates = products.findRecommendableByCategory(product.category).filter { it.id != base }
        val candidateSpecs = specsOf(candidates.map { it.id })
        val better = candidates.mapNotNull { c ->
            val item = SpecProduct(c, candidateSpecs[c.id])
            AlternativePolicy.difference(baseItem, item, direction)?.let { Alternative(c, item.spec, it) }
        }
        val ranked = better.sortedWith(
            compareByDescending<Alternative> { AlternativePolicy.closeness(product, it.product) }
                .thenByDescending { it.product.popularity() },
        )
        return Alternatives(product, baseItem.spec, direction, comparable = true, items = ranked.take(limit))
    }
}
