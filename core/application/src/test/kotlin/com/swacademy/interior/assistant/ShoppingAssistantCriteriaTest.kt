package com.swacademy.interior.assistant

import com.swacademy.interior.assistant.application.port.`in`.AssistantCommand
import com.swacademy.interior.assistant.application.port.`in`.ShoppingAssistantUseCase
import com.swacademy.interior.assistant.application.port.out.LanguageModelException
import com.swacademy.interior.assistant.application.port.out.LanguageModelPort
import com.swacademy.interior.assistant.application.port.out.LlmBlock
import com.swacademy.interior.assistant.application.port.out.LlmMessage
import com.swacademy.interior.assistant.application.port.out.LlmResponse
import com.swacademy.interior.assistant.application.port.out.ToolSpec
import com.swacademy.interior.assistant.application.service.CatalogToolbox
import com.swacademy.interior.assistant.application.service.ShoppingAssistantService
import com.swacademy.interior.assistant.domain.ChatMessage
import com.swacademy.interior.assistant.domain.ChatRole
import com.swacademy.interior.assistant.domain.ShoppingCriteria
import com.swacademy.interior.recommendation.application.fake.CHAIRS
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
import org.junit.jupiter.api.Test

/** 쇼핑 도우미의 상황 기준 (set_criteria). UseCase 인터페이스 기준으로만 테스트한다 */
class ShoppingAssistantCriteriaTest {

    private val fabric = product("F1", CHAIRS, priceKrw = 80_000, materials = setOf("Polyester"), name = "Microfiber Armchair")
    private val leather = product("L1", CHAIRS, priceKrw = 90_000, materials = setOf("Leather"), name = "Club Chair")
    private val fauxNamed = product("L2", CHAIRS, priceKrw = 60_000, materials = emptySet(), name = "Faux Leather Accent Chair")
    private val searches = mutableListOf<SearchProductsQuery>()

    private val catalog = object : BrowseCatalogUseCase {
        override fun search(query: SearchProductsQuery): List<Product> = listOf(leather, fauxNamed, fabric).also { searches += query }
        override fun product(id: ProductId): Product = listOf(leather, fauxNamed, fabric).first { it.id == id }
        override fun anchorCategories(): List<Category> = listOf(CHAIRS)
    }
    private val compatible = object : RecommendCompatibleItemsUseCase {
        override fun recommend(command: RecommendCommand): Recommendation = Recommendation(catalog.product(command.anchorId), emptyList())
    }

    private class ScriptedModel(vararg responses: LlmResponse) : LanguageModelPort {
        private val queue = ArrayDeque(responses.toList())
        val seen = mutableListOf<List<LlmMessage>>()
        override fun isEnabled() = true
        override fun respond(system: String, messages: List<LlmMessage>, tools: List<ToolSpec>): LlmResponse {
            seen += messages.toList()
            return queue.removeFirstOrNull() ?: throw LanguageModelException("응답이 더 없음")
        }
    }

    private fun assistant(model: LanguageModelPort): ShoppingAssistantUseCase =
        ShoppingAssistantService(model, CatalogToolbox(catalog, compatible, TrendingProductsUseCase { emptyList() }))

    private fun show(vararg ids: String) = LlmResponse(
        listOf(
            LlmBlock.ToolCall(
                "s",
                "show_products",
                mapOf("summary" to "골랐어요.", "picks" to ids.map { mapOf("product_id" to it, "reason" to "이유") }, "next_options" to listOf("더 저렴한 것")),
            ),
        ),
    )

    private fun toolResult(model: ScriptedModel, call: Int) =
        (model.seen[call].last().blocks.single() as LlmBlock.ToolResult).content

    @Test
    fun `기준을 정하면 피할 소재·낱말에 걸린 상품이 검색 결과와 답에서 빠지고, 기준이 답에 실려 나간다`() {
        val model = ScriptedModel(
            LlmResponse(
                listOf(
                    LlmBlock.ToolCall(
                        "c",
                        "set_criteria",
                        mapOf("situation" to "고양이 키움", "prefer" to listOf("microfiber"), "avoid" to listOf("leather", "faux leather")),
                    ),
                ),
            ),
            LlmResponse(listOf(LlmBlock.ToolCall("t", "search_products", mapOf("category" to "Chairs")))),
            show("L1", "F1"),
        )

        val reply = assistant(model).chat(AssistantCommand(listOf(ChatMessage(ChatRole.USER, "고양이 키우는데 의자 추천해줘"))))

        assertThat(toolResult(model, 1)).contains("피할 소재: Leather")
        val searched = toolResult(model, 2)
        assertThat(searched).contains("[[F1]]").doesNotContain("[[L1]]").doesNotContain("[[L2]]").contains("2개는 뺐어요")
        assertThat(searches.single().limit).isEqualTo(18) // 빠질 몫까지 넉넉히
        assertThat(reply.products.map { it.id.value }).containsExactly("F1")
        assertThat(reply.criteria).contains("avoid=leather,faux leather")
    }

    @Test
    fun `앞선 답의 기준 표시를 읽어 이어지는 질문에도 같은 기준이 걸린다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("d", "product_detail", mapOf("item_id" to "L1")))),
            LlmResponse(listOf(LlmBlock.ToolCall("e", "product_detail", mapOf("item_id" to "F1")))),
            // 상세를 본 가죽 의자를 모델이 골라도 답에서는 빠진다
            show("L1", "F1"),
        )
        val previous = "이런 의자는 어때요?\n[보여 준 상품: F1]\n[기준: situation=고양이 키움; prefer=microfiber; avoid=leather]"

        val reply = assistant(model).chat(
            AssistantCommand(
                listOf(
                    ChatMessage(ChatRole.USER, "고양이 키우는데 의자"),
                    ChatMessage(ChatRole.ASSISTANT, previous),
                    ChatMessage(ChatRole.USER, "이 가죽 의자는 어때?"),
                ),
            ),
        )

        assertThat(toolResult(model, 1)).contains("주의: 고객 기준의 피할 것에 걸려요 (소재 Leather)")
        assertThat(reply.products.map { it.id.value }).containsExactly("F1")
        assertThat(reply.criteria).contains("situation=고양이 키움")
    }

    @Test
    fun `빈 기준으로 부르면 기준이 풀린다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("c", "set_criteria", mapOf("situation" to "", "prefer" to emptyList<String>(), "avoid" to emptyList<String>())))),
            LlmResponse(listOf(LlmBlock.ToolCall("t", "search_products", mapOf("category" to "Chairs")))),
            show("L1"),
        )
        val previous = "이런 의자는 어때요?\n[기준: situation=고양이 키움; prefer=; avoid=leather]"

        val reply = assistant(model).chat(
            AssistantCommand(listOf(ChatMessage(ChatRole.USER, "의자"), ChatMessage(ChatRole.ASSISTANT, previous), ChatMessage(ChatRole.USER, "가죽도 괜찮아요"))),
        )

        assertThat(toolResult(model, 1)).contains("기준을 풀었어요")
        assertThat(reply.products.map { it.id.value }).containsExactly("L1")
        assertThat(reply.criteria).isNull()
    }

    private val catAnswer = "이런 의자는 어때요?\n[보여 준 상품: F1]\n[기준: situation=고양이 키움; prefer=microfiber; avoid=leather; kept=no]"

    private fun firstUserText(model: ScriptedModel) =
        (model.seen[0].last { it.blocks.firstOrNull() is LlmBlock.Text }.blocks.single() as LlmBlock.Text).text

    @Test
    fun `기준을 세운 뒤 처음 이어 물으면 모델을 부르지 않고 기준을 그대로 둘지 먼저 묻는다`() {
        val model = ScriptedModel()

        val reply = assistant(model).chat(
            AssistantCommand(
                listOf(
                    ChatMessage(ChatRole.USER, "고양이 키우는데 의자"),
                    ChatMessage(ChatRole.ASSISTANT, catAnswer),
                    ChatMessage(ChatRole.USER, "비슷한데 더 저렴한 것"),
                ),
            ),
        )

        assertThat(reply.text).contains("고양이 키움 기준").contains("그대로 두고 찾을까요?")
        assertThat(reply.choices).containsExactly(ShoppingCriteria.KEEP_CHOICE, ShoppingCriteria.DROP_CHOICE)
        assertThat(reply.criteria).contains("ask=비슷한데 더 저렴한 것")
        assertThat(model.seen).isEmpty()
    }

    @Test
    fun `질문에 그 상황이 다시 나오면 묻지 않는다`() {
        val model = ScriptedModel(LlmResponse(listOf(LlmBlock.Text("네!"))))

        val reply = assistant(model).chat(
            AssistantCommand(listOf(ChatMessage(ChatRole.USER, "고양이 의자"), ChatMessage(ChatRole.ASSISTANT, catAnswer), ChatMessage(ChatRole.USER, "고양이 털 덜 붙는 다른 색"))),
        )

        assertThat(reply.choices).isEmpty()
        assertThat(model.seen).hasSize(1)
    }

    private fun answerAsk(choice: String, model: ScriptedModel) = assistant(model).chat(
        AssistantCommand(
            listOf(
                ChatMessage(ChatRole.USER, "고양이 키우는데 의자"),
                ChatMessage(ChatRole.ASSISTANT, catAnswer),
                ChatMessage(ChatRole.USER, "비슷한데 더 저렴한 것"),
                ChatMessage(
                    ChatRole.ASSISTANT,
                    "앞에서 정한 고양이 키움 기준도 그대로 두고 찾을까요?\n[기준: situation=고양이 키움; prefer=microfiber; avoid=leather; kept=no; ask=비슷한데 더 저렴한 것]",
                ),
                ChatMessage(ChatRole.USER, choice),
            ),
        ),
    )

    @Test
    fun `유지를 고르면 원래 질문으로 이어서 찾고 기준을 걸며, 다음부터는 묻지 않는다`() {
        val model = ScriptedModel(LlmResponse(listOf(LlmBlock.ToolCall("t", "search_products", mapOf("category" to "Chairs")))), show("F1"))

        val reply = answerAsk(ShoppingCriteria.KEEP_CHOICE, model)

        assertThat(firstUserText(model)).isEqualTo("비슷한데 더 저렴한 것")
        assertThat(model.seen[0].flatMap { it.blocks }.filterIsInstance<LlmBlock.Text>().map { it.text }).noneMatch { it.contains("[기준:") }
        assertThat(toolResult(model, 1)).doesNotContain("[[L1]]")
        assertThat(reply.criteria).contains("kept=yes").doesNotContain("ask=")

        val next = ScriptedModel(LlmResponse(listOf(LlmBlock.Text("네!"))))
        val again = assistant(next).chat(
            AssistantCommand(listOf(ChatMessage(ChatRole.USER, "의자"), ChatMessage(ChatRole.ASSISTANT, "골랐어요\n[기준: ${reply.criteria}]"), ChatMessage(ChatRole.USER, "더 작은 것"))),
        )
        assertThat(again.choices).isEmpty()
        assertThat(next.seen).hasSize(1)
    }

    @Test
    fun `빼고를 고르면 원래 질문으로 이어서 찾되 기준 없이 찾는다`() {
        val model = ScriptedModel(LlmResponse(listOf(LlmBlock.ToolCall("t", "search_products", mapOf("category" to "Chairs")))), show("L1"))

        val reply = answerAsk(ShoppingCriteria.DROP_CHOICE, model)

        assertThat(firstUserText(model)).isEqualTo("비슷한데 더 저렴한 것")
        assertThat(toolResult(model, 1)).contains("[[L1]]")
        assertThat(reply.products.map { it.id.value }).containsExactly("L1")
        assertThat(reply.criteria).isNull()
    }

    @Test
    fun `모델이 도구 결과를 받고 아무 말 없이 끝내면 한 번 재촉해서 답을 받는다`() {
        val model = ScriptedModel(
            LlmResponse(listOf(LlmBlock.ToolCall("t", "search_products", mapOf("category" to "Chairs")))),
            LlmResponse(emptyList()),
            show("F1"),
        )

        val reply = assistant(model).chat(AssistantCommand(listOf(ChatMessage(ChatRole.USER, "의자 추천해줘"))))

        assertThat(reply.products.map { it.id.value }).containsExactly("F1")
        val nudged = model.seen[2].last()
        assertThat(nudged.blocks.first()).isInstanceOf(LlmBlock.ToolResult::class.java)
        assertThat((nudged.blocks.last() as LlmBlock.Text).text).contains("show_products")
    }

    @Test
    fun `아쉬운 점을 물었는데 답 없이 되묻기만 하면 한 번 돌려보내 답부터 쓰게 한다`() {
        val ask = { answer: String? ->
            LlmResponse(
                listOf(
                    LlmBlock.ToolCall(
                        "a",
                        "ask_user",
                        listOfNotNull("question" to "또 궁금한 게 있으면 골라 주세요.", "options" to listOf("어울리는 조합"), answer?.let { "answer" to it }).toMap(),
                    ),
                ),
            )
        }
        val model = ScriptedModel(ask(null), ask("발판이 얇아서 무거운 짐은 조금 휘어요."))

        val reply = assistant(model).chat(AssistantCommand(listOf(ChatMessage(ChatRole.USER, "아쉬운 점은?"))))

        assertThat(reply.text).isEqualTo("발판이 얇아서 무거운 짐은 조금 휘어요.\n\n또 궁금한 게 있으면 골라 주세요.")
        assertThat(reply.choices).containsExactly("어울리는 조합")
        assertThat((model.seen[1].last().blocks.single() as LlmBlock.ToolResult).isError).isTrue()
    }

    @Test
    fun `고객이 기준 칩을 빼서 마지막 답에 기준이 없으면 예전 답의 기준을 되살리지 않는다`() {
        val model = ScriptedModel(LlmResponse(listOf(LlmBlock.ToolCall("t", "search_products", mapOf("category" to "Chairs")))), show("L1"))

        val reply = assistant(model).chat(
            AssistantCommand(
                listOf(
                    ChatMessage(ChatRole.USER, "고양이 의자"),
                    ChatMessage(ChatRole.ASSISTANT, catAnswer),
                    ChatMessage(ChatRole.USER, "더 작은 것"),
                    ChatMessage(ChatRole.ASSISTANT, "더 작은 의자예요.\n[보여 준 상품: F1]"), // × 로 뺀 뒤라 기준 표시가 없다
                    ChatMessage(ChatRole.USER, "밝은 색으로"),
                ),
            ),
        )

        assertThat(toolResult(model, 1)).contains("[[L1]]")
        assertThat(reply.criteria).isNull()
    }

    @Test
    fun `여러 가지를 답할 때는 요약 한 줄 다음에 항목을 줄마다 붙인다`() {
        val model = ScriptedModel(
            LlmResponse(
                listOf(
                    LlmBlock.ToolCall(
                        "a",
                        "ask_user",
                        mapOf(
                            "answer" to "크게 두 가지가 아쉬워요.",
                            "points" to listOf("발판이 얇아 조금 휘어요", " ", "조립에 30분쯤 걸려요"),
                            "question" to "또 궁금한 게 있으면 골라 주세요.",
                            "options" to listOf("어울리는 조합"),
                        ),
                    ),
                ),
            ),
        )

        val reply = assistant(model).chat(AssistantCommand(listOf(ChatMessage(ChatRole.USER, "아쉬운 점은?"))))

        assertThat(reply.text).isEqualTo("크게 두 가지가 아쉬워요.\n• 발판이 얇아 조금 휘어요\n• 조립에 30분쯤 걸려요\n\n또 궁금한 게 있으면 골라 주세요.")
    }
}
