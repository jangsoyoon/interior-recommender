package com.swacademy.interior.shopping.application.service

import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.RankChange
import com.swacademy.interior.shopping.application.port.`in`.TrendingProduct
import com.swacademy.interior.shopping.application.port.`in`.TrendingProductsUseCase
import com.swacademy.interior.shopping.application.port.`in`.TrendingQuery
import com.swacademy.interior.shopping.application.port.out.ShoppingPopularityPort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class TrendingProductsService(
    private val popularity: ShoppingPopularityPort,
    private val products: ProductRepository,
) : TrendingProductsUseCase {

    override fun trending(query: TrendingQuery): List<TrendingProduct> {
        val from = query.now.minus(query.window)
        // 카탈로그에서 빠진 상품이 섞여 있어도 다음 순위로 채우게 넉넉히 받는다 (빈칸을 리뷰 많은 상품으로 메우지 않게)
        val counted = popularity.mostAdded(from, query.now, query.limit * CURRENT_OVERFETCH)
        // 바로 앞 같은 길이 기간의 순위 (넉넉히 받아서 순위 밖으로 밀려난 상품도 비교한다)
        val previousRank = popularity.mostAdded(from.minus(query.window), from, query.limit * PREVIOUS_OVERFETCH)
            .mapIndexed { i, (id, _) -> id to i + 1 }.toMap()
        val byId = products.findAllByIds(counted.map { ProductId(it.first) }).associateBy { it.id }
        // 카탈로그에서 빠진 상품은 건너뛴다
        val hot = counted.mapNotNull { (id, n) -> byId[ProductId(id)]?.let { it to n } }
            .mapIndexed { i, (product, n) -> TrendingProduct(product, n, changeOf(previousRank[product.id.value], i + 1)) }
        if (hot.size >= query.limit) return hot.take(query.limit)

        val shown = hot.map { it.product.id }.toSet()
        val filler = products.searchByKeyword(null, emptyList(), query.limit + shown.size)
            .filter { it.id !in shown }
            .take(query.limit - hot.size)
            .map { TrendingProduct(it, 0) }
        return hot + filler
    }

    private fun changeOf(previous: Int?, now: Int): RankChange = when {
        previous == null -> RankChange.New
        previous == now -> RankChange.Same
        else -> RankChange.Moved(previous - now)
    }

    companion object {
        private const val PREVIOUS_OVERFETCH = 3
        private const val CURRENT_OVERFETCH = 2
    }
}
