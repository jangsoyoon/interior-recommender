package com.swacademy.interior.curation

import com.swacademy.interior.assistant.application.port.`in`.AssistantException
import com.swacademy.interior.assistant.application.port.out.LanguageModelException
import com.swacademy.interior.assistant.application.port.out.LanguageModelPort
import com.swacademy.interior.assistant.application.port.out.LlmBlock
import com.swacademy.interior.assistant.application.port.out.LlmMessage
import com.swacademy.interior.assistant.application.port.out.LlmResponse
import com.swacademy.interior.assistant.application.port.out.ToolSpec
import com.swacademy.interior.assistant.application.service.CatalogToolbox
import com.swacademy.interior.curation.application.port.`in`.CurateCommand
import com.swacademy.interior.curation.application.port.`in`.CurationException
import com.swacademy.interior.curation.application.port.`in`.HomeTourCuratorUseCase
import com.swacademy.interior.curation.application.port.out.CuratedLookRepository
import com.swacademy.interior.curation.application.service.HomeTourCuratorService
import com.swacademy.interior.curation.domain.CuratedLook
import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.Recommendation
import com.swacademy.interior.shopping.application.port.`in`.TrendingProductsUseCase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 집구경 큐레이터. UseCase 인터페이스 기준으로만 테스트한다 (모델은 정해 둔 응답을 차례로 돌려주는 가짜) */
class HomeTourCuratorUseCaseTest {

    private val all = listOf(product("T1", TABLES), product("C1", CHAIRS), product("C2", CHAIRS), product("C3", CHAIRS))
    private val repo = FakeProductRepository().apply { save(*all.toTypedArray()) }
    private val catalog = object : BrowseCatalogUseCase {
        override fun search(query: SearchProductsQuery): List<Product> = all
        override fun product(id: ProductId): Product = all.first { it.id == id }
        override fun anchorCategories(): List<Category> = listOf(CHAIRS, TABLES)
    }
    private val compatible = object : RecommendCompatibleItemsUseCase {
        override fun recommend(command: RecommendCommand): Recommendation = Recommendation(catalog.product(command.anchorId), emptyList())
    }
    private val toolbox = CatalogToolbox(catalog, compatible, TrendingProductsUseCase { emptyList() })
    private val looks = Looks()

    private class Looks : CuratedLookRepository {
        val store = mutableListOf<CuratedLook>()
        override fun save(look: CuratedLook) = look.also { store += it }
        override fun findById(lookId: String) = store.firstOrNull { it.id == lookId }
        override fun findTop30ByOrderByCreatedAtDesc() = store.sortedByDescending { it.createdAt }.take(30)
    }

    private class ScriptedModel(vararg responses: LlmResponse) : LanguageModelPort {
        private val queue = ArrayDeque(responses.toList())
        override fun isEnabled() = true
        override fun respond(system: String, messages: List<LlmMessage>, tools: List<ToolSpec>): LlmResponse =
            queue.removeFirstOrNull() ?: throw LanguageModelException("응답이 더 없음")
    }

    private fun curator(vararg responses: LlmResponse): HomeTourCuratorUseCase =
        HomeTourCuratorService(ScriptedModel(*responses), toolbox, looks, repo)

    private fun publish(vararg ids: String) = LlmResponse(listOf(LlmBlock.ToolCall("p", "publish_look", mapOf(
        "title" to "따뜻한 원목 식사 공간",
        "story" to "원목 식탁을 중심으로 꾸몄어요.",
        "items" to ids.map { mapOf("item_id" to it, "note" to "$it 를 고른 이유") },
    ))))

    @Test
    fun `찾은 상품으로 방을 꾸며 저장하고, 지어낸 상품은 뺀다`() {
        val view = curator(
            LlmResponse(listOf(LlmBlock.ToolCall("s", "search_products", mapOf("category" to "Tables")))),
            publish("T1", "C1", "C2", "GHOST"),
        ).curate(CurateCommand("원목 식사 공간"))

        assertThat(view.look.items().map { it.itemId }).containsExactly("T1", "C1", "C2")
        assertThat(view.products.keys).containsExactlyInAnyOrder("T1", "C1", "C2")
        assertThat(looks.store).hasSize(1)
    }

    @Test
    fun `규칙에 맞지 않게 발행하면 다시 하게 하고, 끝내 못 하면 실패를 알린다`() {
        val retried = curator(
            LlmResponse(listOf(LlmBlock.ToolCall("s", "search_products", emptyMap()))),
            publish("T1", "GHOST"),                // 찾은 상품 1개뿐 → 다시
            publish("T1", "C1", "C3"),
        ).curate(CurateCommand("식탁"))
        assertThat(retried.look.items()).hasSize(3)

        assertThatThrownBy { curator(publish("GHOST1", "GHOST2", "GHOST3")).curate(CurateCommand("식탁")) }
            .isInstanceOf(AssistantException.Failed::class.java)
    }

    @Test
    fun `없는 방은 찾을 수 없다`() {
        assertThatThrownBy { curator().look("nope") }.isInstanceOf(CurationException.NotFound::class.java)
    }
}
