package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ExportDayQuery
import com.swacademy.interior.recommendation.application.port.`in`.ExportInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecordInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.InteractionEventRepository
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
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
) : BrowseCatalogUseCase {

    override fun search(query: SearchProductsQuery): List<Product> =
        productRepository.searchByKeyword(query.keyword?.trim()?.takeIf { it.isNotEmpty() }, query.categories, query.limit, query.offset)

    override fun anchorCategories(): List<Category> = complementCategoryRepository.anchorCategories()

    override fun product(id: ProductId): Product =
        productRepository.findById(id) ?: throw RecommendationException.ProductNotFound(id)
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
