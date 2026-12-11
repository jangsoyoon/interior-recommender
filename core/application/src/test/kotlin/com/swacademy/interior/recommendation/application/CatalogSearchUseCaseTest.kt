package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeComplementCategoryRepository
import com.swacademy.interior.recommendation.application.fake.FakePersonalTastePort
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.CountProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.ReviewerAccountRepository
import com.swacademy.interior.recommendation.application.service.CatalogQueryService
import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.Color
import com.swacademy.interior.recommendation.domain.PriceRange
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ReviewerAccount
import com.swacademy.interior.recommendation.domain.ReviewerKey
import com.swacademy.interior.recommendation.domain.ReviewerModel
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** 상품 목록 정렬(추천순·인기순·가격순)과 가격대. UseCase 인터페이스 기준으로만 테스트한다. */
class CatalogSearchUseCaseTest {

    // 인기(리뷰 수): T1 > T2 > C1 > C2, 가격: C2 < T2 < C1 < T1, T3 는 가격 없음
    private val t1 = product("T1", TABLES, reviewCount = 40, priceKrw = 400_000)
    private val t2 = product("T2", TABLES, reviewCount = 30, priceKrw = 150_000)
    private val c1 = product("C1", CHAIRS, reviewCount = 20, priceKrw = 200_000)
    private val c2 = product("C2", CHAIRS, reviewCount = 10, priceKrw = 50_000)
    private val t3 = product("T3", TABLES, reviewCount = 5)
    private val products = FakeProductRepository().apply { save(t1, t2, c1, c2, t3) }
    private val taste = FakePersonalTastePort()
    private val liked = mutableMapOf<String, List<ProductId>>()
    private val accounts = SearchAccounts()
    private val service = CatalogQueryService(
        products,
        FakeComplementCategoryRepository(emptyMap()),
        MemberLikesPort { memberId, _ -> liked[memberId].orEmpty() },
        taste,
        accounts,
    )
    private val catalog: BrowseCatalogUseCase = service
    private val counter: CountProductsUseCase = service

    private fun ids(sort: CatalogSort, memberId: String? = null, price: PriceRange = PriceRange.ANY) =
        catalog.search(SearchProductsQuery(sort = sort, memberId = memberId, price = price)).map { it.id.value }

    @Test
    fun `인기순과 가격순, 가격이 없는 상품은 가격순 맨 뒤`() {
        assertThat(ids(CatalogSort.POPULAR)).containsExactly("T1", "T2", "C1", "C2", "T3")
        assertThat(ids(CatalogSort.PRICE_ASC)).containsExactly("C2", "T2", "C1", "T1", "T3")
        assertThat(ids(CatalogSort.PRICE_DESC)).containsExactly("T1", "C1", "T2", "C2", "T3")
    }

    @Test
    fun `가격대를 고르면 그 안의 상품만, 가격이 없는 상품은 빠진다`() {
        assertThat(ids(CatalogSort.PRICE_ASC, price = PriceRange(100_000, 300_000))).containsExactly("T2", "C1")
        assertThat(ids(CatalogSort.POPULAR, price = PriceRange(max = 100_000))).containsExactly("C2")
    }

    @Test
    fun `전체 개수는 품목과 가격대 조건을 따르고 쪽 넘김과는 상관없다`() {
        assertThat(counter.count(SearchProductsQuery())).isEqualTo(5)
        assertThat(counter.count(SearchProductsQuery(categories = setOf(TABLES)))).isEqualTo(3)
        assertThat(counter.count(SearchProductsQuery(categories = setOf(TABLES), price = PriceRange(100_000, 300_000)))).isEqualTo(1)
        assertThat(counter.count(SearchProductsQuery(limit = 1, offset = 3))).isEqualTo(5)
    }

    @Test
    fun `비로그인이거나 취향이 없으면 추천순은 인기순과 같다`() {
        taste.load("m1", mapOf(c2 to 10.0))

        assertThat(ids(CatalogSort.RECOMMENDED)).containsExactly("T1", "T2", "C1", "C2", "T3")
        assertThat(ids(CatalogSort.RECOMMENDED, memberId = "new-member")).containsExactly("T1", "T2", "C1", "C2", "T3")
    }

    @Test
    fun `담은 상품이 있으면 추천순은 취향이 비슷한 상품을 앞으로 당긴다`() {
        liked["m"] = listOf(c1.id)
        taste.load("m1", mapOf(c1 to 0.0, c2 to 10.0, t1 to 0.0, t2 to 0.0))

        val result = ids(CatalogSort.RECOMMENDED, memberId = "m")

        // C2 는 인기 4위지만 취향 점수가 가장 높아 맨 앞으로
        assertThat(result.first()).isEqualTo("C2")
        assertThat(result).containsExactlyInAnyOrder("T1", "T2", "C1", "C2", "T3")
    }

    @Test
    fun `시연 회원은 아무것도 담지 않았어도 학습된 사용자 벡터로 추천순을 매긴다`() {
        accounts.link("demo", ReviewerKey(ReviewerModel.DINING, "U1"))
        taste.user("d1", ReviewerModel.DINING, "U1", mapOf(t3 to 10.0, t1 to 0.0, t2 to 0.0, c1 to 0.0, c2 to 0.0))

        assertThat(ids(CatalogSort.RECOMMENDED, memberId = "demo").first()).isEqualTo("T3")
    }

    @Test
    fun `브랜드 페이지는 그 브랜드 상품만, 이름은 대소문자를 가리지 않는다`() {
        products.save(product("Z1", TABLES, brand = "Zinus", reviewCount = 3), product("Z2", CHAIRS, brand = "ZINUS", reviewCount = 2))

        val found = catalog.search(SearchProductsQuery(brand = "zinus", sort = CatalogSort.POPULAR)).map { it.id.value }

        assertThat(found).containsExactly("Z1", "Z2")
    }

    @Test
    fun `태그 페이지는 스타일이나 색상(세부·큰 색)이 그 태그인 상품만`() {
        products.save(
            product("S1", TABLES, styles = setOf("Contemporary"), reviewCount = 3),
            product("S2", CHAIRS, colors = setOf(Color("Walnut", "Brown")), reviewCount = 2),
            product("S3", CHAIRS, styles = setOf("Rustic"), reviewCount = 1),
        )

        val search = { tag: String -> catalog.search(SearchProductsQuery(tag = tag, sort = CatalogSort.POPULAR)).map { it.id.value } }

        assertThat(search("contemporary")).containsExactly("S1")
        assertThat(search("Brown")).containsExactly("S2")
        assertThat(search("Walnut")).containsExactly("S2")
    }
}

private class SearchAccounts : ReviewerAccountRepository {
    private val store = mutableMapOf<String, ReviewerAccount>()
    fun link(memberId: String, key: ReviewerKey) {
        store[memberId] = ReviewerAccount.link(memberId, key)
    }
    override fun save(account: ReviewerAccount) = account.also { store[it.memberId] = it }
    override fun findByMemberId(memberId: String) = store[memberId]
    override fun findByReviewer(reviewer: ReviewerKey) = store.values.firstOrNull { it.isSameReviewer(reviewer) }
}
