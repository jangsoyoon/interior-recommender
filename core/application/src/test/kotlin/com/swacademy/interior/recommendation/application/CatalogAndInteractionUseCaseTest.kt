package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeComplementCategoryRepository
import com.swacademy.interior.recommendation.application.fake.FakeInteractionEventRepository
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ExportDayQuery
import com.swacademy.interior.recommendation.application.port.`in`.ExportInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecordInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.application.service.CatalogQueryService
import com.swacademy.interior.recommendation.application.service.InteractionService
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.InteractionType
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductAttributes
import com.swacademy.interior.recommendation.domain.ProductId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import com.swacademy.interior.recommendation.domain.RecommendationException
import org.junit.jupiter.api.Test
import java.time.Instant

/** UseCase 인터페이스 기준으로만 테스트한다. */
class CatalogAndInteractionUseCaseTest {

    private val products = FakeProductRepository()
    private val complements = FakeComplementCategoryRepository(mapOf(TABLES to listOf(CHAIRS)))
    private val events = FakeInteractionEventRepository()

    private val catalog: BrowseCatalogUseCase = CatalogQueryService(products, complements)
    private val interactions: RecordInteractionsUseCase = InteractionService(events)
    private val exporter: ExportInteractionsUseCase = InteractionService(events)

    private fun named(id: String, name: String, reviews: Int = 1, category: com.swacademy.interior.recommendation.domain.Category = TABLES) =
        Product(ProductId(id), name, category, ProductAttributes(), reviews)

    private fun event(id: String, type: InteractionType = InteractionType.CLICK, position: Int = 1) = InteractionEvent(
        eventId = id, type = type, occurredAt = Instant.now(), userId = "u_1", sessionId = "s_1",
        recommendationId = "r_1", itemId = ProductId("C1"), anchorItemId = ProductId("T1"),
        position = position, surface = "Chairs", modelVersion = "rules-20261201",
    )

    @Test
    fun `검색어가 이름에 들어간 상품을 리뷰 많은 순으로 찾는다`() {
        products.save(
            named("T1", "Oak Dining Table", reviews = 3),
            named("T2", "Walnut Dining Table", reviews = 10),
            named("T3", "Glass Coffee Table", reviews = 50),
        )

        val found = catalog.search(SearchProductsQuery(keyword = "dining"))

        assertThat(found.map { it.id }).containsExactly(ProductId("T2"), ProductId("T1"))
    }

    @Test
    fun `카테고리로 좁히고 개수를 제한한다`() {
        products.save(named("T1", "Table A"), named("T2", "Table B"), named("C1", "Chair A", category = CHAIRS))

        val found = catalog.search(SearchProductsQuery(categories = setOf(TABLES), limit = 1))

        assertThat(found).hasSize(1)
        assertThat(found.single().category).isEqualTo(TABLES)
    }

    @Test
    fun `여러 품목을 한 번에 찾는다 (큰 분류)`() {
        products.save(named("T1", "Table A"), named("C1", "Chair A", category = CHAIRS), named("X1", "Other", category = com.swacademy.interior.recommendation.domain.Category("Vases")))

        val found = catalog.search(SearchProductsQuery(categories = setOf(TABLES, CHAIRS)))

        assertThat(found.map { it.id.value }).containsExactlyInAnyOrder("T1", "C1")
    }

    @Test
    fun `쪽을 넘기면 앞 쪽과 겹치지 않고 이어진다`() {
        products.save(named("T1", "Table A", reviews = 5), named("T2", "Table B", reviews = 4), named("T3", "Table C", reviews = 3))

        val first = catalog.search(SearchProductsQuery(limit = 2))
        val second = catalog.search(SearchProductsQuery(limit = 2, offset = 2))

        assertThat(first.map { it.id.value }).containsExactly("T1", "T2")
        assertThat(second.map { it.id.value }).containsExactly("T3")
    }

    @Test
    fun `offset 이 음수면 거절한다`() {
        assertThatThrownBy { SearchProductsQuery(offset = -1) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `빈 검색어는 검색어 없이 찾는다`() {
        products.save(named("T1", "Table A"), named("T2", "Table B"))

        assertThat(catalog.search(SearchProductsQuery(keyword = "   "))).hasSize(2)
    }

    @Test
    fun `상품 하나를 번호로 찾는다`() {
        products.save(named("P1", "Oak Table"))

        assertThat(catalog.product(ProductId("P1")).name).isEqualTo("Oak Table")
    }

    @Test
    fun `없는 상품이면 ProductNotFound 예외가 난다`() {
        assertThatThrownBy { catalog.product(ProductId("NOPE")) }
            .isInstanceOf(RecommendationException.ProductNotFound::class.java)
    }

    @Test
    fun `기준 상품으로 고를 수 있는 품목을 돌려준다`() {
        assertThat(catalog.anchorCategories()).containsExactly(TABLES)
    }

    @Test
    fun `행동 기록은 같은 eventId를 한 번만 저장한다`() {
        val first = interactions.record(listOf(event("e1"), event("e2", InteractionType.IMPRESSION), event("e1")))
        val again = interactions.record(listOf(event("e2", InteractionType.IMPRESSION)))

        assertThat(first).isEqualTo(2)
        assertThat(again).isZero()
        assertThat(events.saved.keys).containsExactly("e1", "e2")
    }

    @Test
    fun `하루치 기록을 UTC 자정 기준으로 시각 순서대로 내보낸다`() {
        // 도메인이 미래 시각 기록을 거절하므로, 테스트 날짜는 항상 지난 날로 둔다
        fun at(id: String, time: String) = event(id).copy(occurredAt = Instant.parse(time))
        interactions.record(listOf(
            at("late", "2026-11-14T23:59:59Z"),
            at("b", "2026-11-15T10:00:00Z"),
            at("a", "2026-11-15T00:00:00Z"),
            at("next", "2026-11-16T00:00:00Z"),
        ))

        val day = exporter.exportDay(ExportDayQuery(java.time.LocalDate.parse("2026-11-15")))

        assertThat(day.map { it.eventId }).containsExactly("a", "b")
    }

    @Test
    fun `순위가 1보다 작은 기록은 만들 수 없다`() {
        assertThatThrownBy { event("e1", position = 0) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `노출은 학습용 반응이 아니고 클릭과 저장은 반응이다`() {
        assertThat(InteractionType.IMPRESSION.isFeedback()).isFalse()
        assertThat(InteractionType.CLICK.isFeedback()).isTrue()
        assertThat(InteractionType.SAVE.isFeedback()).isTrue()
    }
}
