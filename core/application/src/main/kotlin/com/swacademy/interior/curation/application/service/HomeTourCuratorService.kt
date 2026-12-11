package com.swacademy.interior.curation.application.service

import com.swacademy.interior.assistant.application.port.`in`.AssistantException
import com.swacademy.interior.assistant.application.port.out.LanguageModelException
import com.swacademy.interior.assistant.application.port.out.LanguageModelPort
import com.swacademy.interior.assistant.application.port.out.LlmBlock
import com.swacademy.interior.assistant.application.port.out.LlmMessage
import com.swacademy.interior.assistant.application.port.out.LlmRole
import com.swacademy.interior.assistant.application.port.out.ToolSpec
import com.swacademy.interior.assistant.application.service.CatalogToolbox
import com.swacademy.interior.curation.application.port.`in`.CurateCommand
import com.swacademy.interior.curation.application.port.`in`.CuratedLookView
import com.swacademy.interior.curation.application.port.`in`.CurationException
import com.swacademy.interior.curation.application.port.`in`.HomeTourCuratorUseCase
import com.swacademy.interior.curation.application.port.out.CuratedLookRepository
import com.swacademy.interior.curation.domain.CuratedItem
import com.swacademy.interior.curation.domain.CuratedLook
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 집구경 큐레이터 (계획 → 찾기 → 조합 → 발행 에이전트).
 * 모델이 search_products 로 중심 가구를 고르고 matching_items 로 어울리는 품목을 살핀 뒤 publish_look 으로 방을 발행한다.
 * 발행할 때 고른 상품은 이번에 도구로 실제로 받은 상품이어야 한다 (지어낸 상품은 거른다)
 */
@Service
class HomeTourCuratorService(
    private val model: LanguageModelPort,
    private val toolbox: CatalogToolbox,
    private val looks: CuratedLookRepository,
    private val products: ProductRepository,
) : HomeTourCuratorUseCase {

    override fun curate(command: CurateCommand): CuratedLookView {
        if (!model.isEnabled()) throw AssistantException.Unavailable()
        val conversation = mutableListOf(
            LlmMessage(LlmRole.USER, listOf(LlmBlock.Text("주제: ${command.theme}\n이 주제로 방 하나를 꾸며 주세요."))),
        )
        val seen = linkedMapOf<String, Product>()
        try {
            repeat(MAX_ROUNDS) { round ->
                // 마지막 차례에는 발행 도구만 남겨 꼭 마무리하게 한다
                val tools = if (round < MAX_ROUNDS - 1) TOOLS else listOf(PUBLISH)
                val response = model.respond(systemPrompt(), conversation, tools)
                val calls = response.toolCalls()
                if (calls.isEmpty()) {
                    conversation += LlmMessage(LlmRole.ASSISTANT, response.blocks)
                    conversation += LlmMessage(LlmRole.USER, listOf(LlmBlock.Text("publish_look 으로 방을 발행해 주세요.")))
                    return@repeat
                }
                calls.firstOrNull { it.name == PUBLISH.name }?.let { publish ->
                    val look = toLook(command.theme, publish.input, seen)
                    if (look != null) return view(looks.save(look))
                }
                conversation += LlmMessage(LlmRole.ASSISTANT, response.blocks)
                conversation += LlmMessage(LlmRole.USER, calls.map { call ->
                    if (call.name == PUBLISH.name) {
                        LlmBlock.ToolResult(call.id, "발행하지 못했어요: 상품은 이번에 도구로 찾은 것 중 서로 다른 ${CuratedLook.MIN_ITEMS}~${CuratedLook.MAX_ITEMS}개여야 하고, 제목·이야기가 필요해요.", isError = true)
                    } else {
                        runCatching { LlmBlock.ToolResult(call.id, toolbox.run(call, null, seen)) } // 모두에게 보여 줄 방이라 개인 취향은 넣지 않는다
                            .getOrElse { LlmBlock.ToolResult(call.id, "도구 실행 실패: ${it.message}", isError = true) }
                    }
                })
            }
        } catch (e: LanguageModelException) {
            throw AssistantException.Failed(e)
        }
        throw AssistantException.Failed(IllegalStateException("큐레이터가 방을 완성하지 못했어요"))
    }

    @Transactional(readOnly = true)
    override fun looks(): List<CuratedLookView> = looks.findTop30ByOrderByCreatedAtDesc().map(::view)

    @Transactional(readOnly = true)
    override fun look(lookId: String): CuratedLookView = view(looks.findById(lookId) ?: throw CurationException.NotFound(lookId))

    /** 발행 입력을 꾸민 방으로. 이번에 받지 않은 상품은 빼고, 규칙(상품 수·길이)에 맞지 않으면 null */
    private fun toLook(theme: String, input: Map<String, Any?>, seen: Map<String, Product>): CuratedLook? {
        val items = (input["items"] as? List<*>).orEmpty().mapNotNull { raw ->
            val row = raw as? Map<*, *> ?: return@mapNotNull null
            val id = (row["item_id"] as? String)?.trim()?.takeIf { it in seen } ?: return@mapNotNull null
            CuratedItem(id, (row["note"] as? String).orEmpty())
        }
        return runCatching {
            CuratedLook.publish(theme, (input["title"] as? String).orEmpty(), (input["story"] as? String).orEmpty(), items)
        }.getOrNull()
    }

    private fun view(look: CuratedLook) =
        CuratedLookView(look, products.findAllByIds(look.items().map { ProductId(it.itemId) }).associateBy { it.id.value })

    private fun systemPrompt(): String = """
        너는 인테리어 쇼핑몰 "룸메이트"의 집구경 큐레이터야. 주어진 주제로 실제 판매 상품만 써서 방 하나를 꾸민다.

        순서
        1. 주제에 맞는 중심 가구 하나를 search_products 로 찾는다 (예: 침실이면 Beds, 거실이면 Sofas, 서재면 Desks). 스타일·색은 tag 로 좁힌다.
        2. 고른 중심 가구로 matching_items 를 불러 어울리는 품목 후보를 본다. 필요하면 search_products 로 품목을 더 찾는다.
        3. 스타일·색·소재가 한 방처럼 이어지게 서로 다른 품목 4~7개를 고른다 (중심 가구 포함, 같은 품목 두 개는 피한다).
        4. publish_look 으로 발행한다:
           - title: 18자 안팎의 한국어 방 이름 (예: "햇살 드는 원목 침실")
           - story: 해요체 3~4문장. 방의 분위기, 색·소재를 어떻게 맞췄는지, 이런 사람에게 맞는다는 내용
           - items: 고른 상품마다 item_id 와 note (왜 골랐는지 한 줄, 30자 안팎)

        규칙
        - 상품은 도구 결과에 나온 것만 쓴다 (item_id 는 [[ ]] 안의 값). 지어내지 않는다.
        - 도구는 꼭 필요한 만큼만 (보통 3~5번) 부르고 발행한다.

        품목: ${toolbox.categories().joinToString(", ") { it.name }}
    """.trimIndent()

    companion object {
        const val MAX_ROUNDS = 8

        val PUBLISH = ToolSpec(
            "publish_look",
            "꾸민 방을 발행한다 (마지막 단계)",
            CatalogToolbox.obj(
                "title" to CatalogToolbox.str("방 이름 (한국어, 18자 안팎)"),
                "story" to CatalogToolbox.str("방 이야기 (해요체 3~4문장)"),
                "items" to mapOf(
                    "type" to "array",
                    "description" to "고른 상품 4~7개",
                    "items" to CatalogToolbox.obj(
                        "item_id" to CatalogToolbox.str("상품 ID"),
                        "note" to CatalogToolbox.str("고른 이유 한 줄"),
                        required = listOf("item_id", "note"),
                    ),
                ),
                required = listOf("title", "story", "items"),
            ),
        )

        // 취향·내 방 도구는 빼고 (특정 고객이 아니라 모두에게 보여 줄 방이라) 검색·상품·어울림·인기만
        val TOOLS: List<ToolSpec> = CatalogToolbox.SPECS.filter {
            it.name in setOf(CatalogToolbox.SEARCH, CatalogToolbox.DETAIL, CatalogToolbox.MATCHING, CatalogToolbox.TRENDING)
        } + PUBLISH
    }
}
