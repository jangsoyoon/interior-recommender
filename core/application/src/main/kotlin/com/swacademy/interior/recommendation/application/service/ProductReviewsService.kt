package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.`in`.ProductReviews
import com.swacademy.interior.recommendation.application.port.`in`.ProductReviewsQuery
import com.swacademy.interior.recommendation.application.port.`in`.ProductReviewsUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.application.port.out.ProductReviewQueryPort
import com.swacademy.interior.recommendation.domain.RecommendationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class ProductReviewsService(
    private val products: ProductRepository,
    private val reviews: ProductReviewQueryPort,
) : ProductReviewsUseCase {

    /** 요약은 첫 쪽에서만 계산한다 (더 보기 때는 화면이 이미 갖고 있다) */
    override fun reviews(query: ProductReviewsQuery): ProductReviews {
        products.findById(query.itemId) ?: throw RecommendationException.ProductNotFound(query.itemId)
        val summary = if (query.offset == 0) reviews.summaryOf(query.itemId) else null
        val items = reviews.page(query.itemId, query.sort, query.limit, query.offset)
        return ProductReviews(summary, items)
    }
}
