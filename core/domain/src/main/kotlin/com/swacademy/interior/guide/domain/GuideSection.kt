package com.swacademy.interior.guide.domain

/**
 * 서비스 이용 안내 한 꼭지 (예: "사진으로 시작하기는 어떻게 써요?").
 * 도우미가 서비스 사용법 질문에 이 글만 근거로 답한다 (지어내지 않게)
 *
 * @param pages 이 꼭지가 설명하는 화면 주소. 끝이 별표(*)면 그 아래 모든 주소 (예: "/rooms/" 뒤 별표)
 */
class GuideSection(
    val id: String,
    val title: String,
    val pages: List<String>,
    val body: String,
) {
    init {
        require(title.isNotBlank()) { "안내 제목이 비었습니다" }
        require(body.isNotBlank()) { "안내 본문이 비었습니다 ($title)" }
    }

    /** 이 꼭지가 지금 화면(path)을 설명하는지 */
    fun describes(path: String): Boolean = pages.any { page ->
        if (page.endsWith("*")) path.startsWith(page.dropLast(1)) else path == page
    }

    /** 질문과 얼마나 맞는지. 제목에 걸린 낱말은 두 배로 센다 */
    fun relevance(query: String): Double {
        val q = GuideText.grams(query)
        if (q.isEmpty()) return 0.0
        val inTitle = q.count { it in titleGrams }
        val inBody = q.count { it in bodyGrams }
        return (inTitle * 2.0 + inBody) / q.size
    }

    private val titleGrams by lazy { GuideText.grams(title) }
    private val bodyGrams by lazy { GuideText.grams(body) }
}

/** 한국어는 조사가 붙어 낱말이 갈라지므로 두 글자씩(2-gram) 잘라 비교한다. 영어·숫자는 낱말 그대로 */
object GuideText {
    private val WORD = Regex("[a-z0-9]+|[가-힣]+")
    /** 질문마다 붙는 말 ("어떻게 해요", "뭐예요")은 맞춰 보지 않는다 (모든 꼭지에 걸려서) */
    private val STOP = setOf(
        "어떻", "떻게", "하나", "나요", "해요", "에요", "이에", "어요", "있어", "하면", "는데", "인가", "가요",
        "뭐예", "예요", "뭔가", "돼요", "되나", "써요", "알려", "려줘", "궁금",
    )

    fun grams(text: String): Set<String> =
        WORD.findAll(text.lowercase()).flatMap { m ->
            val w = m.value
            if (w.first() in 'a'..'z' || w.first().isDigit()) sequenceOf(w)
            else if (w.length == 1) emptySequence()
            else (0 until w.length - 1).asSequence().map { w.substring(it, it + 2) }
        }.filterNot { it in STOP }.toSet()
}

/**
 * 안내서 한 권: "## 제목" 으로 꼭지를 나누고, 꼭지 첫 줄의 "pages:" (예: /start, /rooms/ 뒤 별표) 로 화면을 잇는다
 */
class ServiceGuide(val sections: List<GuideSection>) {

    /** 질문과 맞는 꼭지 (맞는 정도 순, 기준 이하는 버린다) */
    fun search(query: String, limit: Int = 3): List<GuideSection> =
        sections.map { it to it.relevance(query) }
            .filter { it.second >= MIN_RELEVANCE }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }

    /** 지금 화면을 설명하는 꼭지 */
    fun forPage(path: String): List<GuideSection> = sections.filter { it.describes(path) }

    companion object {
        const val MIN_RELEVANCE = 0.25

        fun parse(markdown: String): ServiceGuide {
            val sections = markdown.split(Regex("(?m)^## ")).drop(1).mapIndexedNotNull { i, block ->
                val lines = block.lines()
                val title = lines.first().trim()
                val pagesLine = lines.drop(1).firstOrNull { it.trim().startsWith("pages:") }
                val pages = pagesLine?.substringAfter("pages:")?.split(',')?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()
                val body = lines.drop(1).filterNot { it === pagesLine }.joinToString("\n").trim()
                if (title.isBlank() || body.isBlank()) null else GuideSection("g${i + 1}", title, pages, body)
            }
            return ServiceGuide(sections)
        }
    }
}
