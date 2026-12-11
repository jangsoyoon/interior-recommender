package com.swacademy.interior.assistant.domain

/** 쇼핑 도우미 대화의 한 마디 (화면 ↔ 서버) */
enum class ChatRole { USER, ASSISTANT }

class ChatMessage(val role: ChatRole, text: String) {
    val text: String = text.trim()

    init {
        require(this.text.isNotEmpty()) { "빈 메시지는 보낼 수 없습니다" }
        require(this.text.length <= AssistantPolicy.MAX_MESSAGE_CHARS) { "메시지는 ${AssistantPolicy.MAX_MESSAGE_CHARS}자까지 보낼 수 있습니다" }
    }
}

/** 도우미 규칙: 대화 길이·도구 호출 횟수·보여 줄 상품 수 */
object AssistantPolicy {
    const val MAX_MESSAGE_CHARS = 1_000
    /** 서버에 보내는 최근 대화 (오래된 것은 버린다) */
    const val MAX_HISTORY = 12
    /** 한 번 답할 때 도구를 부르는 최대 횟수 (끝없이 찾지 않게) */
    const val MAX_TOOL_ROUNDS = 5
    const val MAX_PRODUCTS = 8

    /** 최근 대화만 남기고, 맨 앞이 도우미 말이면 뺀다 (모델은 사용자 말로 시작해야 한다) */
    fun trim(history: List<ChatMessage>): List<ChatMessage> =
        history.takeLast(MAX_HISTORY).dropWhile { it.role == ChatRole.ASSISTANT }
}

/**
 * 답에 적힌 상품 표시 [[상품ID]] 를 찾아 화면에 카드로 보여 줄 상품을 고른다.
 * 도구 결과로 실제로 받은 상품만 인정한다 (모델이 지어낸 ID 는 버린다). 표시는 글에서 지운다
 */
object ProductMentions {
    private val MARK = Regex("""\[\[([A-Za-z0-9_-]{1,32})]]""")

    fun extract(text: String, known: Set<String>): Mentioned {
        val ids = MARK.findAll(text).map { it.groupValues[1] }.filter { it in known }.distinct().take(AssistantPolicy.MAX_PRODUCTS).toList()
        val cleaned = text.replace(MARK, "").replace(Regex("""[ \t]{2,}"""), " ").replace(Regex(""" +([.,!?)])"""), "$1").trim()
        return Mentioned(cleaned, ids)
    }
}

class Mentioned(val text: String, val productIds: List<String>)
