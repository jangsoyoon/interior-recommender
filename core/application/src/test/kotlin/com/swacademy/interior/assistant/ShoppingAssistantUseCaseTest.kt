package com.swacademy.interior.assistant

import com.swacademy.interior.assistant.application.port.`in`.AssistantCommand
import com.swacademy.interior.assistant.application.port.`in`.AssistantException
import com.swacademy.interior.assistant.application.port.`in`.ShoppingAssistantUseCase
import com.swacademy.interior.assistant.application.port.out.LanguageModelException
import com.swacademy.interior.assistant.application.port.out.LanguageModelPort
import com.swacademy.interior.assistant.application.port.out.LlmBlock
import com.swacademy.interior.assistant.application.port.out.LlmMessage
import com.swacademy.interior.assistant.application.port.out.LlmResponse
import com.swacademy.interior.assistant.application.port.out.ToolSpec
import com.swacademy.interior.assistant.application.port.`in`.ConversationHistoryUseCase
import com.swacademy.interior.assistant.application.port.`in`.ConversationNotFound
import com.swacademy.interior.assistant.application.port.out.AssistantConversationRepository
import com.swacademy.interior.assistant.application.service.CatalogToolbox
import com.swacademy.interior.assistant.application.service.ConversationHistoryService
import com.swacademy.interior.assistant.domain.AssistantConversation
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.assistant.application.service.ShoppingAssistantService
import com.swacademy.interior.assistant.domain.ChatMessage
import com.swacademy.interior.assistant.domain.ChatRole
import com.swacademy.interior.recommendation.application.fake.CHAIRS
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

/** 쇼핑 도우미. UseCase 인터페이스 기준으로만 테스트한다 (모델은 정해 둔 응답을 차례로 돌려주는 가짜) */
class ShoppingAssistantUseCaseTest {

    private val chairs = listOf(product("C1", CHAIRS, priceKrw = 50_000), product("C2", CHAIRS, priceKrw = 90_000))
    private val searches = mutableListOf<SearchProductsQuery>()

    private val catalog = object : BrowseCatalogUseCase {
        override fun search(query: SearchProductsQuery): List<Product> = chairs.also { searches += query }
        override fun product(id: ProductId): Product = (chairs + product("T1", TABLES)).first { it.id == id }
        override fun anchorCategories(): List<Category> = listOf(CHAIRS, TABLES)
    }
    private val compatible = object : RecommendCompatibleItemsUseCase {
        override fun recommend(command: RecommendCommand): Recommendation = Recommendation(catalog.product(command.anchorId), emptyList())
    }
    private val trending = TrendingProductsUseCase { emptyList() }

    private class ScriptedModel(vararg responses: LlmResponse, val enabled: Boolean = true) : LanguageModelPort {
        private val queue = ArrayDeque(responses.toList())
        val seen = mutableListOf<List<LlmMessage>>()
        override fun isEnabled() = enabled
        override fun respond(system: String, messages: List<LlmMessage>, tools: List<ToolSpec>): LlmResponse {
            seen += messages.toList()
            return queue.removeFirstOrNull() ?: throw LanguageModelException("응답이 더 없음")
        }
    }

    private val conversations = Conversations()

    private fun assistant(model: LanguageModelPort): ShoppingAssistantUseCase =
        ShoppingAssistantService(model, CatalogToolbox(catalog, compatible, trending), conversations)

    private class Conversations : AssistantConversationRepository {
        val store = mutableMapOf<String, AssistantConversation>()
        override fun save(conversation: AssistantConversation) = conversation.also { store[it.id] = it }
        override fun findById(conversationId: String) = store[conversationId]
        override fun findTop30ByMemberIdOrderByUpdatedAtDesc(memberId: String) =
            store.values.filter { it.memberId == memberId }.sortedByDescending { it.updatedAt }.take(30)
        override fun delete(conversation: AssistantConversation) {
            store.remove(conversation.id)
        }
    }
    private fun ask(text: String) = AssistantCommand(listOf(ChatMessage(ChatRole.USER, text)))

    @Test
    fun `도구로 찾은 상품만 카드로 보여 주고, 가격 조건은 검색에 그대로 넘긴다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("t1", "search_products", mapOf("category" to "Chairs", "max_price" to 100000)))),
            LlmResponse(listOf(LlmBlock.Text("가벼운 의자 [[C1]] 와 튼튼한 [[C2]] 를 골랐어요. [[NOPE]]"))),
        )

        val reply = assistant(model).chat(ask("10만원 이하 의자"))

        assertThat(reply.products.map { it.id.value }).containsExactly("C1", "C2")
        assertThat(reply.text).doesNotContain("[[")
        assertThat(reply.usedTools).containsExactly("search_products")
        assertThat(searches.single().price.max).isEqualTo(100_000)
        assertThat(searches.single().categories).containsExactly(CHAIRS)
        // 두 번째 호출에는 도구 결과가 들어간다
        assertThat(model.seen[1].last().blocks.single()).isInstanceOf(LlmBlock.ToolResult::class.java)
    }

    @Test
    fun `모르는 품목은 무시하고, 도구 실패는 모델에게 알려 이어 간다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("t1", "product_detail", mapOf("item_id" to "ZZZ")))),
            LlmResponse(listOf(LlmBlock.ToolCall("t2", "search_products", mapOf("category" to "Spaceships")))),
            LlmResponse(listOf(LlmBlock.Text("[[C1]] 어때요?"))),
        )

        val reply = assistant(model).chat(ask("우주선 의자"))

        assertThat((model.seen[1].last().blocks.single() as LlmBlock.ToolResult).isError).isTrue()
        assertThat(searches.single().categories).isEmpty()
        assertThat(reply.products.map { it.id.value }).containsExactly("C1")
    }

    @Test
    fun `막연한 요청이면 되묻고 선택지를 준다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("t1", "ask_user", mapOf("question" to "어떤 스타일을 원하세요?", "options" to listOf("모던", "원목 내추럴", "", "상관없어요"))))),
        )

        val reply = assistant(model).chat(ask("러그 추천해줘"))

        assertThat(reply.text).isEqualTo("어떤 스타일을 원하세요?")
        assertThat(reply.choices).containsExactly("모던", "원목 내추럴", "상관없어요")
        assertThat(reply.products).isEmpty()
    }

    @Test
    fun `로그인 회원의 대화는 남고 이어 가면 같은 대화에 쌓이며, 남의 대화는 볼 수 없다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.Text("안녕하세요!"))),
            LlmResponse(listOf(LlmBlock.Text("다시 안녕하세요!"))),
        )
        val chat = assistant(model)
        val history: ConversationHistoryUseCase = ConversationHistoryService(conversations, FakeProductRepository())

        val first = chat.chat(AssistantCommand(listOf(ChatMessage(ChatRole.USER, "안녕")), memberId = "m1"))
        val second = chat.chat(AssistantCommand(listOf(ChatMessage(ChatRole.USER, "또 안녕")), memberId = "m1", conversationId = first.conversationId))

        assertThat(second.conversationId).isEqualTo(first.conversationId)
        assertThat(history.conversations("m1").single().title).isEqualTo("안녕")
        assertThat(history.conversation("m1", first.conversationId!!).conversation.turns()).hasSize(4)
        assertThatThrownBy { history.conversation("other", first.conversationId!!) }.isInstanceOf(ConversationNotFound::class.java)
    }

    @Test
    fun `로그인하지 않으면 대화를 남기지 않는다`() {
        val reply = assistant(ScriptedModel(LlmResponse(listOf(LlmBlock.Text("안녕하세요!"))))).chat(ask("안녕"))

        assertThat(reply.conversationId).isNull()
        assertThat(conversations.store).isEmpty()
    }

    @Test
    fun `모델이 꺼져 있거나 실패하면 알린다`() {
        assertThatThrownBy { assistant(ScriptedModel(enabled = false)).chat(ask("의자")) }
            .isInstanceOf(AssistantException.Unavailable::class.java)
        assertThatThrownBy { assistant(ScriptedModel()).chat(ask("의자")) }
            .isInstanceOf(AssistantException.Failed::class.java)
    }
}
