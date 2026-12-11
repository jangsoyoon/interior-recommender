package com.swacademy.interior.assistant.domain

import com.swacademy.interior.recommendation.domain.Product

/**
 * 상황 질문("고양이 키워요", "아이가 있어요")에 도우미가 스스로 세운 기준.
 * 좋은 것(prefer)은 찾는 데 쓰고, 피할 것(avoid)은 서버가 후보에서 뺀다.
 * 프롬프트에 "가죽은 피해"라고 적어도 모델이 고를 수 있어서, 피할 것은 코드로 막는다.
 *
 * 피할 것 하나는 두 갈래로 거른다
 *  - 카탈로그 소재 표준 값에 걸리면 소재 태그로 (faux leather → Leather)
 *  - 그리고 늘 상품 이름의 낱말로 (shag, loop, faux leather …: 소재 태그가 비어 있는 상품도 잡는다)
 *
 * 이어지는 질문("더 저렴한 것")에 기준을 그대로 걸지는 고객이 정한다.
 *  - 기준을 세운 답 다음의 첫 이어 묻기에서 한 번 묻는다 (awaiting: 물어보는 중, 원래 질문을 들고 있다)
 *  - "유지"를 고르면 kept 가 되어 그 뒤로는 묻지 않는다. "빼고"를 고르면 기준이 사라진다
 */
class ShoppingCriteria private constructor(
    /** 고객 상황 한마디 (예: "고양이 키움") */
    val situation: String,
    /** 좋은 것 (영어 낱말, 설명·리뷰 검색에 쓴다) */
    val prefer: List<String>,
    /** 소재 태그로 거를 것 (카탈로그 표준 값) */
    val avoidMaterials: Set<String>,
    /** 상품 이름 낱말로 거를 것 (소문자) */
    val avoidWords: List<String>,
    /** 고객이 이어지는 질문에도 이 기준을 두기로 골랐다 */
    val kept: Boolean = false,
    /** 기준을 둘지 묻는 중일 때, 그 전에 고객이 했던 질문 (답을 고르면 이 질문으로 이어서 찾는다) */
    val pendingQuestion: String? = null,
) {
    private val wordPatterns = avoidWords.map { Regex("\\b${Regex.escape(it)}\\b", RegexOption.IGNORE_CASE) }

    fun isEmpty(): Boolean = prefer.isEmpty() && avoidMaterials.isEmpty() && avoidWords.isEmpty()

    fun hasAvoid(): Boolean = avoidMaterials.isNotEmpty() || avoidWords.isNotEmpty()

    /** 이 상품이 피할 것에 걸리면 그 까닭 (예: "소재 Leather", "이름에 shag"), 아니면 null */
    fun violation(product: Product): String? {
        product.attributes.materials.firstOrNull { m -> avoidMaterials.any { it.equals(m, ignoreCase = true) } }
            ?.let { return "소재 $it" }
        wordPatterns.indexOfFirst { it.containsMatchIn(product.name) }.takeIf { it >= 0 }
            ?.let { return "이름에 ${avoidWords[it]}" }
        return null
    }

    fun allows(product: Product): Boolean = violation(product) == null

    /** 고객이 "유지"를 골랐다: 그 뒤 이어 묻기에서는 다시 묻지 않는다 */
    fun keep(): ShoppingCriteria = ShoppingCriteria(situation, prefer, avoidMaterials, avoidWords, kept = true)

    /** 기준을 둘지 묻는다: 고객의 원래 질문을 들고 있다가, 답을 고르면 그 질문으로 이어 간다 */
    fun awaiting(question: String): ShoppingCriteria =
        ShoppingCriteria(situation, prefer, avoidMaterials, avoidWords, kept, question.trim().take(200))

    /** 묻던 것을 내려놓는다 (고객이 답 대신 다른 말을 했을 때) */
    fun resume(): ShoppingCriteria = ShoppingCriteria(situation, prefer, avoidMaterials, avoidWords, kept)

    /** 같은 상황을 다시 세웠으면 고객이 앞서 고른 "유지"를 이어받는다 */
    fun inheritFrom(previous: ShoppingCriteria): ShoppingCriteria =
        if (previous.kept && previous.situation == situation) keep() else this

    /** 고객 말에 이 상황이 다시 나왔는지 (예: 상황 "고양이 키움", 말 "고양이 털 덜 붙는 다른 색") */
    fun isMentionedIn(text: String): Boolean =
        situation.split(' ').map { it.trim() }.filter { it.length >= 2 }
            .any { word -> text.contains(word.take(maxOf(2, word.length - 1))) }

    /** 고객에게 보여 줄 짧은 이름 (예: "고양이 키움 기준") */
    fun label(): String = situation.ifBlank { "상황" } + " 기준"

    /** 모델·도구 결과용 한 줄 */
    fun describe(): String = listOfNotNull(
        situation.takeIf { it.isNotBlank() }?.let { "상황: $it" },
        prefer.takeIf { it.isNotEmpty() }?.let { "좋은 것: ${it.joinToString(", ")}" },
        avoidMaterials.takeIf { it.isNotEmpty() }?.let { "피할 소재: ${it.joinToString(", ")}" },
        avoidWords.takeIf { it.isNotEmpty() }?.let { "이름으로 피할 낱말: ${it.joinToString(", ")}" },
    ).joinToString(" · ")

    /**
     * 다음 질문까지 기준을 들고 가는 표시. 화면이 도우미 답 끝에 [기준: …] 으로 붙여 다시 보낸다
     * (예: "situation=고양이 키움; prefer=microfiber; avoid=leather,shag; kept=no; ask=더 저렴한 것")
     */
    fun encode(): String = listOfNotNull(
        "situation=${situation.clean()}",
        "prefer=${prefer.joinToString(",")}",
        "avoid=${avoidWords.joinToString(",")}",
        "kept=${if (kept) "yes" else "no"}",
        pendingQuestion?.let { "ask=${it.clean()}" },
    ).joinToString("; ")

    companion object {
        /** 카탈로그 소재 표준 값 (interior-data 파이프라인이 정규화한 값) */
        val MATERIALS = listOf(
            "Wood", "Metal", "Polyester", "Plastic", "Glass", "Fabric", "Cotton", "Stainless Steel", "Ceramic", "Porcelain",
            "Leather", "Linen", "Crystal", "Paper", "Stoneware", "Bamboo", "Natural Fiber", "Melamine", "Silicone", "Stone",
        )

        /** 소재 표준 값으로 바꿔 읽는 다른 이름 */
        private val SYNONYMS = mapOf(
            "faux leather" to "Leather", "pu leather" to "Leather", "vegan leather" to "Leather",
            "leatherette" to "Leather", "bonded leather" to "Leather", "jute" to "Natural Fiber",
            "sisal" to "Natural Fiber", "rattan" to "Natural Fiber", "wicker" to "Natural Fiber",
            "steel" to "Metal", "iron" to "Metal", "aluminum" to "Metal", "tempered glass" to "Glass",
        )

        /** 기준을 둘지 물을 때의 선택지 */
        const val KEEP_CHOICE = "기준 유지하고 찾기"
        const val DROP_CHOICE = "기준 빼고 찾기"

        private const val MAX_TERMS = 6
        private val TERM = Regex("^[a-z][a-z \\-]{1,29}$")
        private val SEPARATORS = Regex("[;=\\[\\]\\n]")
        private val MARK = Regex("\\n?\\[기준: ([^\\]]*)]")
        /** 고객이 칩의 × 로 기준을 뺐다는 표시 (화면이 마지막 도우미 답 끝에 붙여 보낸다) */
        private val CLEARED = Regex("\\n?\\[기준 해제]")

        val NONE = ShoppingCriteria("", emptyList(), emptySet(), emptyList())

        private fun String.clean() = replace(SEPARATORS, " ").trim()

        /**
         * 모델이 낸 기준을 다듬는다. 낱말은 영어 소문자 1~3낱말만, 많아야 6개.
         * 소재 표준 값을 통째로 피하는 건 그 낱말이 소재 이름 자체일 때만 (예: "sharp metal edges" 로 금속 전부를 빼지 않는다)
         */
        fun of(situation: String?, prefer: List<String>, avoid: List<String>): ShoppingCriteria {
            val avoidWords = clean(avoid)
            val avoidMaterials = avoidWords.mapNotNull { term ->
                SYNONYMS[term] ?: MATERIALS.firstOrNull { it.equals(term, ignoreCase = true) }
            }.toSet()
            return ShoppingCriteria(
                situation = situation.orEmpty().trim().take(40),
                prefer = clean(prefer),
                avoidMaterials = avoidMaterials,
                avoidWords = avoidWords,
            )
        }

        /**
         * 가장 최근 도우미 답에 실린 [기준: …] 을 읽는다. 그 답에 없으면 null.
         * 기준이 걸려 있는 동안은 모든 답에 실리므로, 마지막 답에 없으면 고객이 뺐거나(×) 풀린 것이다
         * (예전 답의 기준을 되살리지 않는다)
         */
        fun lastIn(assistantTexts: List<String>): ShoppingCriteria? {
            val raw = assistantTexts.lastOrNull()?.let { MARK.findAll(it).lastOrNull()?.groupValues?.get(1) } ?: return null
            val fields = raw.split(';').mapNotNull { part ->
                val (key, value) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                key.trim() to value.trim()
            }.toMap()
            val list = { key: String -> fields[key].orEmpty().split(',').map(String::trim).filter(String::isNotEmpty) }
            val base = of(fields["situation"], list("prefer"), list("avoid")).takeUnless { it.isEmpty() } ?: return null
            val kept = if (fields["kept"] == "yes") base.keep() else base
            return fields["ask"]?.takeIf { it.isNotBlank() }?.let(kept::awaiting) ?: kept
        }

        /** 모델에게 보낼 글에서 [기준: …] · [기준 해제] 표시를 뺀다 (지금 걸린 기준은 따로 알려 준다) */
        fun strip(text: String): String = text.replace(MARK, "").replace(CLEARED, "")

        /** 고객이 방금 기준을 직접 뺐는지 (마지막 도우미 답에 [기준 해제]) */
        fun clearedIn(assistantTexts: List<String>): Boolean = assistantTexts.lastOrNull()?.let { CLEARED.containsMatchIn(it) } == true

        private fun clean(terms: List<String>): List<String> =
            terms.map { it.trim().lowercase().replace(Regex("\\s+"), " ") }
                .filter { TERM.matches(it) && it.split(' ').size <= 3 }
                .distinct()
                .take(MAX_TERMS)
    }
}
