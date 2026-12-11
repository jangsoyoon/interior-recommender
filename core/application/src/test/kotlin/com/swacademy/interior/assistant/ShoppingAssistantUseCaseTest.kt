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
    fun `show_products 로 답하면 요약 한 줄과 상품별 이유, 다음 선택지가 나뉘어 나오고 지어낸 상품은 빠진다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("t1", "search_products", mapOf("category" to "Chairs")))),
            LlmResponse(
                listOf(
                    LlmBlock.ToolCall(
                        "t2",
                        "show_products",
                        mapOf(
                            "summary" to "가볍고 튼튼한 의자로 골랐어요.",
                            "picks" to listOf(
                                mapOf("product_id" to "C2", "reason" to "튼튼한 원목", "pros" to listOf("오래 써요", ""), "rank_why" to "가장 튼튼해요"),
                                mapOf("product_id" to "NOPE", "reason" to "지어낸 상품"),
                                mapOf("product_id" to "C1", "reason" to ""),
                            ),
                            "next_options" to listOf("더 저렴한 것", "다른 색으로"),
                        ),
                    ),
                ),
            ),
        )

        val reply = assistant(model).chat(ask("의자 추천해줘"))

        assertThat(reply.text).isEqualTo("가볍고 튼튼한 의자로 골랐어요.")
        assertThat(reply.products.map { it.id.value }).containsExactly("C2", "C1")
        assertThat(reply.notes).containsExactlyEntriesOf(mapOf("C2" to "튼튼한 원목 ¦ +오래 써요 ¦ #가장 튼튼해요"))
        assertThat(reply.choices).containsExactly("더 저렴한 것", "다른 색으로")
        assertThat(reply.usedTools).containsExactly("search_products", "show_products")
    }

    @Test
    fun `다른 후보를 달라 하면 앞서 보여 준 상품은 빼고 새 상품만 보여 준다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("t1", "search_products", mapOf("category" to "Chairs")))),
            LlmResponse(
                listOf(
                    LlmBlock.ToolCall(
                        "t2",
                        "show_products",
                        mapOf(
                            "summary" to "방금 본 의자보다 튼튼한 후보예요.",
                            "picks" to listOf(mapOf("product_id" to "C1", "reason" to "이미 본 것"), mapOf("product_id" to "C2", "reason" to "새 후보")),
                        ),
                    ),
                ),
            ),
        )
        val history = listOf(
            ChatMessage(ChatRole.USER, "의자 추천해줘"),
            ChatMessage(ChatRole.ASSISTANT, "이런 의자들은 어때요?\n[보여 준 상품: C1]"),
            ChatMessage(ChatRole.USER, "다른 후보 비교"),
        )

        val reply = assistant(model).chat(AssistantCommand(history))

        assertThat(reply.products.map { it.id.value }).containsExactly("C2")
    }

    @Test
    fun `상품 설명은 explain_product 로 장점·스타일·어울림을 나눠 담아 상품 하나로 보여 준다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("t1", "search_products", mapOf("category" to "Chairs")))),
            LlmResponse(
                listOf(
                    LlmBlock.ToolCall(
                        "t2",
                        "explain_product",
                        mapOf(
                            "product_id" to "C1",
                            "pros" to listOf("가벼움", "쌓아 보관"),
                            "style_tags" to listOf("모던", "화이트"),
                            "fit" to "밝은 방에 잘 어울려요",
                            "con" to "등받이가 낮아요",
                            "next_options" to listOf("어울리는 조합"),
                        ),
                    ),
                ),
            ),
        )

        val reply = assistant(model).chat(ask("「의자」 이 상품 어때요? (C1)"))

        assertThat(reply.products.map { it.id.value }).containsExactly("C1")
        assertThat(reply.notes["C1"]).isEqualTo("밝은 방에 잘 어울려요 ¦ +가벼움 ¦ +쌓아 보관 ¦ -등받이가 낮아요 ¦ @모던 ¦ @화이트")
        assertThat(reply.choices).containsExactly("어울리는 조합")
    }

    @Test
    fun `답을 쓴 뒤 되묻으면 답을 버리지 않고 답 다음에 질문과 선택지를 붙인다`() {
        val model = ScriptedModel(
            LlmResponse(
                listOf(
                    LlmBlock.Text("조립이 조금 번거롭고 서랍 레일이 가벼운 편이에요."),
                    LlmBlock.ToolCall("t1", "ask_user", mapOf("question" to "또 궁금한 게 있으면 골라 주세요.", "options" to listOf("어울리는 조합", "다른 후보 비교"))),
                ),
            ),
        )

        val reply = assistant(model).chat(ask("아쉬운 점은?"))

        assertThat(reply.text).isEqualTo("조립이 조금 번거롭고 서랍 레일이 가벼운 편이에요.\n\n또 궁금한 게 있으면 골라 주세요.")
        assertThat(reply.choices).containsExactly("어울리는 조합", "다른 후보 비교")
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
