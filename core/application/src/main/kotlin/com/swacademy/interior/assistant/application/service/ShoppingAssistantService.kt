package com.swacademy.interior.assistant.application.service

import com.swacademy.interior.assistant.application.port.`in`.AssistantCommand
import com.swacademy.interior.assistant.application.port.`in`.AssistantException
import com.swacademy.interior.assistant.application.port.`in`.AssistantReply
import com.swacademy.interior.assistant.application.port.`in`.ShoppingAssistantUseCase
import com.swacademy.interior.assistant.application.port.out.LanguageModelException
import com.swacademy.interior.assistant.application.port.out.LanguageModelPort
import com.swacademy.interior.assistant.application.port.out.LlmBlock
import com.swacademy.interior.assistant.application.port.out.LlmMessage
import com.swacademy.interior.assistant.application.port.out.LlmRole
import com.swacademy.interior.assistant.application.port.out.ToolSpec
import com.swacademy.interior.assistant.domain.AssistantPolicy
import com.swacademy.interior.assistant.domain.ChatRole
import com.swacademy.interior.assistant.domain.ProductMentions
import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.PriceRange
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.TrendingProductsUseCase
import com.swacademy.interior.shopping.application.port.`in`.TrendingQuery
import org.springframework.stereotype.Service

/**
 * 쇼핑 도우미 (ReAct 고리): 모델이 도구를 부르면 서비스 UseCase 로 실행해 결과를 돌려주고, 글로 답할 때까지 되풀이한다.
 * 도구 결과로 받은 상품만 기억해 두었다가, 답에 [[상품ID]] 로 적힌 것만 카드로 보여 준다 (지어낸 상품을 막는다)
 */
@Service
class ShoppingAssistantService(
    private val model: LanguageModelPort,
    private val catalog: BrowseCatalogUseCase,
    private val compatible: RecommendCompatibleItemsUseCase,
    private val trending: TrendingProductsUseCase,
) : ShoppingAssistantUseCase {

    override fun chat(command: AssistantCommand): AssistantReply {
        if (!model.isEnabled()) throw AssistantException.Unavailable()
        val history = AssistantPolicy.trim(command.messages)
        require(history.isNotEmpty() && history.last().role == ChatRole.USER) { "마지막 메시지는 사용자 질문이어야 합니다" }

        val conversation = history.map { LlmMessage(if (it.role == ChatRole.USER) LlmRole.USER else LlmRole.ASSISTANT, listOf(LlmBlock.Text(it.text))) }.toMutableList()
        val seen = linkedMapOf<String, Product>()
        val used = mutableListOf<String>()
        val system = systemPrompt(command.memberId != null)

        try {
            repeat(AssistantPolicy.MAX_TOOL_ROUNDS + 1) { round ->
                // 마지막 차례에는 도구 없이 답하게 한다 (끝없이 찾지 않게)
                val tools = if (round < AssistantPolicy.MAX_TOOL_ROUNDS) TOOLS else emptyList()
                val response = model.respond(system, conversation, tools)
                val calls = response.toolCalls()
                if (calls.isEmpty()) return reply(response.text(), seen, used)
                conversation += LlmMessage(LlmRole.ASSISTANT, response.blocks)
                conversation += LlmMessage(LlmRole.USER, calls.map { call ->
                    used += call.name
                    runCatching { LlmBlock.ToolResult(call.id, run(call, command.memberId, seen)) }
                        .getOrElse { LlmBlock.ToolResult(call.id, "도구 실행 실패: ${it.message}", isError = true) }
                })
            }
        } catch (e: LanguageModelException) {
            throw AssistantException.Failed(e)
        }
        return reply("원하시는 상품을 찾는 데 시간이 오래 걸렸어요. 조금 더 구체적으로 말씀해 주세요.", seen, used)
    }

    private fun reply(text: String, seen: Map<String, Product>, used: List<String>): AssistantReply {
        val mentioned = ProductMentions.extract(text, seen.keys)
        return AssistantReply(mentioned.text.ifBlank { "찾은 상품이에요." }, mentioned.productIds.mapNotNull { seen[it] }, used.distinct())
    }

    // ── 도구 ──

    private fun run(call: LlmBlock.ToolCall, memberId: String?, seen: MutableMap<String, Product>): String {
        val input = call.input
        return when (call.name) {
            "search_products" -> {
                val category = input.str("category")?.let(::Category)?.takeIf { it in catalog.anchorCategories() }
                val products = catalog.search(
                    SearchProductsQuery(
                        keyword = input.str("query"),
                        categories = setOfNotNull(category),
                        limit = (input.int("limit") ?: 6).coerceIn(1, 10),
                        price = PriceRange(input.long("min_price"), input.long("max_price")),
                        sort = CatalogSort.of(input.str("sort")),
                        memberId = memberId,
                        tag = input.str("tag"),
                    ),
                )
                if (products.isEmpty()) "조건에 맞는 상품이 없어요. 조건(가격·태그·검색어)을 넓혀 다시 찾아보세요."
                else products.onEach { seen[it.id.value] = it }.joinToString("\n", transform = ::line)
            }
            "product_detail" -> {
                val product = catalog.product(ProductId(input.str("item_id") ?: return "item_id 가 필요해요"))
                seen[product.id.value] = product
                line(product)
            }
            "matching_items" -> {
                val id = input.str("item_id") ?: return "item_id 가 필요해요"
                val recommendation = compatible.recommend(RecommendCommand(ProductId(id), topN = 3, memberId = memberId))
                seen[recommendation.anchor.id.value] = recommendation.anchor
                if (recommendation.groups.isEmpty()) "함께 추천할 품목이 없어요."
                else recommendation.groups.joinToString("\n\n") { group ->
                    "## ${group.category.name}\n" + group.items.joinToString("\n") { item -> seen[item.product.id.value] = item.product; line(item.product) }
                }
            }
            "trending" -> {
                val list = trending.trending(TrendingQuery(limit = (input.int("limit") ?: 8).coerceIn(1, 10)))
                if (list.isEmpty()) "아직 인기 순위가 없어요."
                else list.mapIndexed { i, t -> seen[t.product.id.value] = t.product; "${i + 1}위 · 담은 사람 ${t.addedBy}명 · ${line(t.product)}" }.joinToString("\n")
            }
            else -> "모르는 도구예요: ${call.name}"
        }
    }

    /** 도구 결과 한 줄: 모델이 [[ID]] 로 다시 적을 수 있게 ID 를 앞에 */
    private fun line(p: Product): String {
        val a = p.attributes
        val parts = listOfNotNull(
            "[[${p.id.value}]] ${p.name}",
            "품목 ${p.category.name}",
            p.price?.let { "가격 %,d원".format(it.krw) },
            a.brand?.let { "브랜드 $it" },
            a.styles.takeIf { it.isNotEmpty() }?.let { "스타일 ${it.joinToString(",")}" },
            a.colors.takeIf { it.isNotEmpty() }?.let { c -> "색 ${c.joinToString(",") { it.name }}" },
            a.materials.takeIf { it.isNotEmpty() }?.let { "소재 ${it.joinToString(",")}" },
            "리뷰 %,d".format(p.popularity()),
        )
        return parts.joinToString(" | ")
    }

    private fun systemPrompt(loggedIn: Boolean): String = """
        너는 인테리어 쇼핑몰 "룸메이트"의 쇼핑 도우미야. 고객이 말로 원하는 가구·소품을 설명하면 도구로 상품을 직접 찾아 골라 준다.

        규칙
        - 상품은 반드시 도구 결과에 나온 것만 추천한다. 지어내지 않는다.
        - 추천하는 상품마다 문장 안에 [[상품ID]] 를 적는다 (화면이 이 표시로 상품 카드를 보여 준다). 많아야 6개.
        - 답은 한국어로 2~4문장. 왜 골랐는지(스타일·색·소재·가격)를 짧게 말한다. 목록 기호·제목은 쓰지 않는다.
        - 가격 조건은 원 단위로 search_products 의 min_price·max_price 에 넣는다 ("10만원 이하" → max_price 100000).
        - 품목은 아래 영어 이름으로 category 에 넣는다. 맞는 품목이 없으면 query 에 영어 검색어를 넣는다.
        - 스타일·색·소재 조건은 tag 에 영어 표준 값 하나로 넣는다 (예: Modern, Minimalist, Mid-Century Modern, Farmhouse, Wood, Metal, White, Black, Brown, Beige, Gray).
        - "이거랑 어울리는 것"을 물으면 matching_items, "요즘 인기"는 trending 을 쓴다.
        - 쇼핑과 관계없는 질문에는 짧게 쇼핑 도우미라고 말하고 인테리어 질문으로 돌린다.
        - ${if (loggedIn) "로그인한 고객이라 sort 를 recommended 로 두면 취향(담은 상품·리뷰)이 반영된다." else "로그인하지 않은 고객이다."}

        품목: ${catalog.anchorCategories().joinToString(", ") { it.name }}
    """.trimIndent()

    companion object {
        private fun obj(vararg props: Pair<String, Map<String, Any?>>, required: List<String> = emptyList()) =
            mapOf("type" to "object", "properties" to props.toMap(), "required" to required)

        private fun str(description: String) = mapOf("type" to "string", "description" to description)
        private fun num(description: String) = mapOf("type" to "integer", "description" to description)

        val TOOLS = listOf(
            ToolSpec(
                "search_products",
                "카탈로그에서 상품을 찾는다. 품목·가격·태그·검색어로 좁히고 정렬한다",
                obj(
                    "category" to str("품목 영어 이름 (시스템 안내의 품목 목록 중 하나)"),
                    "query" to str("상품 이름 검색어 (영어). 품목으로 충분하면 비운다"),
                    "min_price" to num("최저 가격 (원)"),
                    "max_price" to num("최고 가격 (원)"),
                    "tag" to str("스타일·색·소재 태그 하나 (영어 표준 값)"),
                    "sort" to mapOf("type" to "string", "enum" to listOf("recommended", "popular", "price_asc", "price_desc")),
                    "limit" to num("가져올 개수 (1~10, 기본 6)"),
                ),
            ),
            ToolSpec("product_detail", "상품 하나의 정보", obj("item_id" to str("상품 ID"), required = listOf("item_id"))),
            ToolSpec(
                "matching_items",
                "기준 상품과 어울리는 다른 품목 상품 (예: 식탁 → 의자·식기). 서비스의 어울림 추천을 그대로 쓴다",
                obj("item_id" to str("기준 상품 ID"), required = listOf("item_id")),
            ),
            ToolSpec("trending", "최근 7일 많이 담는 상품 순위", obj("limit" to num("개수 (1~10)"))),
        )

        private fun Map<String, Any?>.str(key: String): String? = (this[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        private fun Map<String, Any?>.long(key: String): Long? = when (val v = this[key]) {
            is Number -> v.toLong()
            is String -> v.toLongOrNull()
            else -> null
        }
        private fun Map<String, Any?>.int(key: String): Int? = long(key)?.toInt()
    }
}
