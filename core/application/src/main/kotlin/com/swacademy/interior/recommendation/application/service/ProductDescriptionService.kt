package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.DescribedProduct
import com.swacademy.interior.recommendation.application.port.`in`.ProductDescriptionUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductDescriptionRepository
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class ProductDescriptionService(
    private val products: ProductRepository,
    private val descriptions: ProductDescriptionRepository,
) : ProductDescriptionUseCase {

    override fun description(id: ProductId): String? = descriptions.findBody(id)

    override fun reviews(id: ProductId): String? = descriptions.findReviews(id)?.takeIf { it.isNotBlank() }

    override fun search(query: String, categories: Set<Category>, limit: Int): List<DescribedProduct> {
        val q = query.trim()
        require(q.length in 2..200) { "검색어는 2~200자여야 합니다" }
        require(limit in 1..20) { "limit 은 1~20 사이여야 합니다" }
        val hits = descriptions.search(q, categories, limit)
        val byId = products.findAllByIds(hits.map { it.productId }).associateBy { it.id }
        return hits.mapNotNull { hit -> byId[hit.productId]?.let { DescribedProduct(it, hit.snippet, hit.reviewSnippet?.takeIf { s -> s.isNotBlank() }) } }
    }
}
