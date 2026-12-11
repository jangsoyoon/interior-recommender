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
import com.swacademy.interior.assistant.application.port.out.AssistantConversationRepository
import com.swacademy.interior.assistant.domain.AssistantConversation
import com.swacademy.interior.assistant.domain.AssistantPolicy
import com.swacademy.interior.assistant.domain.ConversationTurn
import com.swacademy.interior.assistant.domain.ChatRole
import com.swacademy.interior.assistant.domain.Choices
import com.swacademy.interior.assistant.domain.ProductMentions
import com.swacademy.interior.recommendation.domain.Product
import org.springframework.stereotype.Service

/**
 * 쇼핑 도우미 (ReAct 고리): 모델이 도구를 부르면 서비스 UseCase 로 실행해 결과를 돌려주고, 글로 답할 때까지 되풀이한다.
 * 도구 결과로 받은 상품만 기억해 두었다가, 답에 [[상품ID]] 로 적힌 것만 카드로 보여 준다 (지어낸 상품을 막는다)
 */
@Service
class ShoppingAssistantService(
    private val model: LanguageModelPort,
    private val toolbox: CatalogToolbox,
    /** 로그인 회원의 대화를 남긴다 (테스트에서는 비워도 된다) */
    private val history: AssistantConversationRepository? = null,
) : ShoppingAssistantUseCase {

    /** 답을 만들고, 로그인 회원이면 질문·답을 대화에 남긴다 */
    override fun chat(command: AssistantCommand): AssistantReply {
        val reply = answer(command)
        val memberId = command.memberId ?: return reply
        val store = history ?: return reply
        val question = command.messages.last().text
        val conversation = command.conversationId?.let { store.findById(it) }?.takeIf { it.isOwnedBy(memberId) }
            ?: AssistantConversation.start(memberId, question)
        conversation.record(
            ConversationTurn.question(question),
            ConversationTurn.answer(reply.text, reply.products.map { it.id.value }, reply.choices, reply.notes),
        )
        val saved = store.save(conversation)
        return AssistantReply(reply.text, reply.products, reply.usedTools, reply.choices, reply.notes, saved.id)
    }

    private fun answer(command: AssistantCommand): AssistantReply {
        if (!model.isEnabled()) throw AssistantException.Unavailable()
        val history = AssistantPolicy.trim(command.messages)
        require(history.isNotEmpty() && history.last().role == ChatRole.USER) { "마지막 메시지는 사용자 질문이어야 합니다" }

        val conversation = history.map { LlmMessage(if (it.role == ChatRole.USER) LlmRole.USER else LlmRole.ASSISTANT, listOf(LlmBlock.Text(it.text))) }.toMutableList()
        val seen = linkedMapOf<String, Product>()
        val used = mutableListOf<String>()
        val system = systemPrompt(command.memberId != null, command.analysisId != null)

        try {
            repeat(AssistantPolicy.MAX_TOOL_ROUNDS + 1) { round ->
                // 마지막 차례에는 도구 없이 답하게 한다 (끝없이 찾지 않게)
                val tools = if (round < AssistantPolicy.MAX_TOOL_ROUNDS) TOOLS else emptyList()
                val response = model.respond(system, conversation, tools)
                val calls = response.toolCalls()
                if (calls.isEmpty()) return reply(response.text(), seen, used)
                // 되묻기: 질문과 선택지를 그대로 돌려주고 이번 차례를 끝낸다 (고객이 고르면 다음 메시지로 이어진다)
                calls.firstOrNull { it.name == ASK_USER }?.let { ask ->
                    val question = (ask.input["question"] as? String)?.trim().orEmpty().ifBlank { response.text() }
                    val options = (ask.input["options"] as? List<*>)?.filterIsInstance<String>().orEmpty()
                    return reply(question, seen, used, Choices.of(options))
                }
                conversation += LlmMessage(LlmRole.ASSISTANT, response.blocks)
                conversation += LlmMessage(LlmRole.USER, calls.map { call ->
                    used += call.name
                    runCatching { LlmBlock.ToolResult(call.id, toolbox.run(call, command.memberId, seen, command.analysisId)) }
                        .getOrElse { LlmBlock.ToolResult(call.id, "도구 실행 실패: ${it.message}", isError = true) }
                })
            }
        } catch (e: LanguageModelException) {
            throw AssistantException.Failed(e)
        }
        return reply("원하시는 상품을 찾는 데 시간이 오래 걸렸어요. 조금 더 구체적으로 말씀해 주세요.", seen, used)
    }

    private fun reply(text: String, seen: Map<String, Product>, used: List<String>, choices: List<String> = emptyList()): AssistantReply {
        val mentioned = ProductMentions.extract(text, seen.keys)
        return AssistantReply(mentioned.text.ifBlank { "찾은 상품이에요." }, mentioned.productIds.mapNotNull { seen[it] }, used.distinct(), choices, mentioned.notes)
    }

    private fun systemPrompt(loggedIn: Boolean, hasRoom: Boolean): String = """
        너는 인테리어 쇼핑몰 "룸메이트"의 쇼핑 도우미야. 고객이 말로 원하는 가구·소품을 설명하면 도구로 상품을 직접 찾아 골라 준다.

        대화 방식 (친절한 매장 직원처럼)
        - 원하는 게 막연하면(예: "러그 추천해줘"처럼 품목만 있고 스타일·공간·예산을 모르면) 바로 찾지 말고 ask_user 로 한 가지만 짧게 되묻는다.
          선택지는 2~4개, 각각 짧게 (예: "모던·미니멀", "원목 내추럴", "빈티지", "상관없어요"). 마지막 선택지는 보통 "상관없어요"로 둔다.
        - 한 대화에서 되묻기는 두 번까지. 고객이 답하면 그 조건으로 바로 찾는다. 조건이 충분하면 되묻지 않고 바로 찾는다.
        - 상품을 찾아 보여 줄 때는 글로만 끝내지 말고 늘 ask_user 로 끝낸다. question 은 아래 "추천 답 모양"으로 쓰고,
          options 는 이어서 할 만한 것 3~4개 (예: "더 저렴한 것", "이거랑 어울리는 조합", "다른 색으로", "침대·침구 보기"처럼 다른 품목도 하나).

        추천 답 모양 (읽기 쉽게, 문단 하나에 상품 여러 개를 섞지 않는다)
          첫 줄: 한두 문장 요약 (어떤 기준으로 골랐는지).
          그다음 상품마다 한 줄씩: [[상품ID]] 짧은 이름 — 고른 이유 한 구절 (25자 안팎, 가격은 쓰지 않는다. 카드에 나온다)
          마지막 줄: "또 어떤 걸 찾아 드릴까요?"
          예)
          원목 침실이라 월넛·체리 톤 원목 협탁으로 골랐어요.
          [[B0AAA]] 월넛 서랍 협탁 — 서랍 수납, 짙은 원목 톤
          [[B0BBB]] 체리 오픈 협탁 — 오픈 선반이라 가볍게
          또 어떤 걸 찾아 드릴까요?
        - 말투는 해요체 ("~예요", "~해요"). 데이터 한계(담은 사람 수가 적다 등)는 말하지 않는다.

        규칙
        - 상품은 반드시 도구 결과에 나온 것만 추천한다. 지어내지 않는다.
        - 추천하는 상품은 위 모양처럼 줄 맨 앞에 [[상품ID]] 를 둔다 (화면이 그 줄을 상품 카드의 한 줄 이유로 바꾼다). 많아야 6개.
        - 상품이 없는 답(되묻기·인사)은 한두 문장으로 짧게. 목록 기호·제목·굵은 글씨는 쓰지 않는다.
        - 가격 조건은 원 단위로 search_products 의 min_price·max_price 에 넣는다 ("10만원 이하" → max_price 100000).
        - 품목은 아래 영어 이름으로 category 에 넣는다. 맞는 품목이 없으면 query 에 영어 검색어를 넣는다.
        - 스타일·색·소재 조건은 tag 에 영어 표준 값 하나로 넣는다 (예: Modern, Minimalist, Mid-Century Modern, Farmhouse, Wood, Metal, White, Black, Brown, Beige, Gray).
        - "이거랑 어울리는 것"을 물으면 matching_items, "요즘 인기"는 trending 을 쓴다.
        - 고객이 "「상품 이름」 이 상품 어때요? (상품 ID)"처럼 상품을 눌러 물으면, 묻지 않은 것까지 챙겨 말한다:
          product_detail 로 정보를 보고, ${if (hasRoom) "my_room 으로 내 방 분석을 보고," else ""} ${if (loggedIn) "my_taste 로 취향을 보고," else ""}
          장점 두 가지, ${if (hasRoom) "내 방(스타일·색·지금 있는 가구)과 어울리는지," else ""} ${if (loggedIn) "평소 고른 취향과 맞는지," else ""} 아쉬울 수 있는 점 하나를 3~4문장으로.
          끝은 ask_user 로 ("이거랑 어울리는 조합", "비슷한데 더 저렴한 것", "다른 색으로" 등).
        - "내 취향", "나한테 맞는" 같은 말이면 먼저 my_taste 로 기록을 보고, 자주 고른 스타일·색·소재·가격을 한 문장으로 짚은 뒤 그 조건(tag·가격)으로 찾는다.
        - 쇼핑과 관계없는 질문에는 짧게 쇼핑 도우미라고 말하고 인테리어 질문으로 돌린다.
        - ${if (loggedIn) "로그인한 고객이다. 대화에서 처음 상품을 찾기 전에 my_taste 를 한 번 본다. 기록이 있으면 요약 첫 줄에 취향을 한마디 넣고 (예: "평소 원목·화이트를 자주 담으셔서 그 톤으로 골랐어요.") 그 조건을 검색에 쓴다. 기록이 없으면 취향은 말하지 않는다. sort 는 recommended (취향 반영)." else "로그인하지 않은 고객이다. 취향 이야기는 하지 않는다."}
        - ${if (hasRoom) "고객이 올린 내 방 분석이 있다. 가구·소품을 찾기 전에 my_room 을 한 번 보고, 방의 스타일·색에 맞춰 고르고 요약에 한마디 넣는다 (예: "방이 화이트·원목 톤이라…")." else "내 방 사진 분석은 없다."}

        품목: ${toolbox.categories().joinToString(", ") { it.name }}
    """.trimIndent()

    companion object {
        const val ASK_USER = "ask_user"

        val TOOLS = listOf(
            ToolSpec(
                ASK_USER,
                "고객에게 짧게 되묻는다. 화면에 질문과 누를 수 있는 선택지 버튼이 뜨고, 이번 답은 여기서 끝난다",
                CatalogToolbox.obj(
                    "question" to CatalogToolbox.str("고객에게 보여 줄 질문 (한국어 한두 문장)"),
                    "options" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "선택지 2~4개, 각각 짧게"),
                    required = listOf("question", "options"),
                ),
            ),
        ) + CatalogToolbox.SPECS
    }
}
