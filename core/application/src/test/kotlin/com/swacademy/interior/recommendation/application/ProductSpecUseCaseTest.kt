package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.ProductSpecUseCase
import com.swacademy.interior.recommendation.application.port.out.ProductSpecRepository
import com.swacademy.interior.recommendation.application.service.ProductSpecService
import com.swacademy.interior.recommendation.domain.AlternativeDirection
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductSpec
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** 다른 후보 찾기. UseCase 인터페이스 기준으로만 테스트한다. */
class ProductSpecUseCaseTest {

    private val products = FakeProductRepository()
    private val specStore = mutableMapOf<ProductId, ProductSpec>()
    private val specs: ProductSpecUseCase = ProductSpecService(products, object : ProductSpecRepository {
        override fun findAllByIds(ids: Collection<ProductId>): List<ProductSpec> = ids.mapNotNull { specStore[it] }
    })

    private fun spec(id: String, vararg values: Pair<String, Int>) {
        val m = values.toMap()
        specStore[ProductId(id)] = ProductSpec(
            ProductId(id), widthCm = m["w"], depthCm = m["d"], drawers = m["drawers"], shelves = m["shelves"],
            storage = m["storage"], tone = m["tone"],
        )
    }

    @Test
    fun `수납이 더 많은 후보는 스펙 숫자로 확인된 것만, 실제 차이와 함께 준다`() {
        products.save(
            product("BASE", TABLES, priceKrw = 58_000),
            product("SAME", TABLES, priceKrw = 75_000, reviewCount = 900),
            product("MORE", TABLES, priceKrw = 80_000),
            product("NOSPEC", TABLES, priceKrw = 60_000, reviewCount = 5_000),
        )
        spec("BASE", "drawers" to 1, "shelves" to 1, "storage" to 2)
        spec("SAME", "drawers" to 1, "shelves" to 1, "storage" to 2)
        spec("MORE", "drawers" to 3, "shelves" to 1, "storage" to 4)

        val result = specs.alternatives(ProductId("BASE"), AlternativeDirection.MORE_STORAGE)

        assertThat(result.comparable).isTrue()
        assertThat(result.items.map { it.product.id.value }).containsExactly("MORE")
        assertThat(result.items.single().difference).isEqualTo("수납 2 → 4/5, 서랍 1 → 3")
    }

    @Test
    fun `더 저렴한 후보는 15% 이상 싼 것만`() {
        products.save(
            product("BASE", TABLES, priceKrw = 100_000),
            product("A", TABLES, priceKrw = 90_000),
            product("B", TABLES, priceKrw = 70_000),
        )

        val result = specs.alternatives(ProductId("BASE"), AlternativeDirection.CHEAPER)

        assertThat(result.items.map { it.product.id.value }).containsExactly("B")
        assertThat(result.items.single().difference).isEqualTo("가격 100,000원 → 70,000원 (30% 저렴)")
    }

    @Test
    fun `기준 상품에 비교할 스펙이 없으면 짐작하지 않고 비교할 수 없다고 알린다`() {
        products.save(product("BASE", TABLES), product("X", TABLES))
        spec("X", "tone" to 1)

        val result = specs.alternatives(ProductId("BASE"), AlternativeDirection.LIGHTER)

        assertThat(result.comparable).isFalse()
        assertThat(result.items).isEmpty()
    }
}
