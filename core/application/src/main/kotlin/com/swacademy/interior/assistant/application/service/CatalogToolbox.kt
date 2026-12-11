package com.swacademy.interior.assistant.application.service

import com.swacademy.interior.assistant.application.port.out.LlmBlock
import com.swacademy.interior.assistant.application.port.out.ToolSpec
import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ReviewerAccountUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.PriceRange
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.BookmarkUseCase
import com.swacademy.interior.shopping.application.port.`in`.CartUseCase
import com.swacademy.interior.shopping.application.port.`in`.TrendingProductsUseCase
import com.swacademy.interior.shopping.application.port.`in`.TrendingQuery
import org.springframework.stereotype.Component

/**
 * 에이전트(쇼핑 도우미 · 집구경 큐레이터)가 함께 쓰는 서비스 도구. 각 도구는 기존 UseCase 를 그대로 부른다.
 * 결과는 모델이 읽을 짧은 글로, 상품은 [[ID]] 를 앞에 붙여 돌려준다. 실행 중 받은 상품은 seen 에 모은다
 */
@Component
class CatalogToolbox(
    private val catalog: BrowseCatalogUseCase,
    private val compatible: RecommendCompatibleItemsUseCase,
    private val trending: TrendingProductsUseCase,
    private val bookmarks: BookmarkUseCase? = null,
    private val carts: CartUseCase? = null,
    private val reviewers: ReviewerAccountUseCase? = null,
    private val analyses: GetRoomAnalysisUseCase? = null,
) {
    fun categories(): List<Category> = catalog.anchorCategories()

    /** @param analysisId 이 브라우저에서 마지막으로 본 내 방 분석 (있으면 어울림·내 방 도구가 그 방을 기준으로) */
    fun run(call: LlmBlock.ToolCall, memberId: String?, seen: MutableMap<String, Product>, analysisId: String? = null): String {
        val input = call.input
        return when (call.name) {
            SEARCH -> {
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
            DETAIL -> {
                val product = catalog.product(ProductId(input.str("item_id") ?: return "item_id 가 필요해요"))
                seen[product.id.value] = product
                line(product)
            }
            MATCHING -> {
                val id = input.str("item_id") ?: return "item_id 가 필요해요"
                val recommendation = compatible.recommend(RecommendCommand(ProductId(id), topN = 3, analysisId = analysisId, memberId = memberId))
                seen[recommendation.anchor.id.value] = recommendation.anchor
                if (recommendation.groups.isEmpty()) "함께 추천할 품목이 없어요."
                else recommendation.groups.joinToString("\n\n") { group ->
                    "## ${group.category.name}\n" + group.items.joinToString("\n") { item -> seen[item.product.id.value] = item.product; line(item.product) }
                }
            }
            TRENDING -> {
                val list = trending.trending(TrendingQuery(limit = (input.int("limit") ?: 8).coerceIn(1, 10)))
                if (list.isEmpty()) "아직 인기 순위가 없어요."
                else list.mapIndexed { i, t -> seen[t.product.id.value] = t.product; "${i + 1}위 · ${line(t.product)}" }.joinToString("\n")
            }
            MY_TASTE -> myTaste(memberId)
            MY_ROOM -> myRoom(analysisId)
            else -> "모르는 도구예요: ${call.name}"
        }
    }

    /**
     * 로그인 회원이 담은 상품(북마크·장바구니)과 남긴 리뷰(시연 회원의 학습 데이터 구매)로 취향을 센다.
     * 모델은 이 숫자를 보고 "원목·내추럴을 자주 고르셨어요"처럼 말하고, 검색 조건(tag·가격)으로 쓴다
     */
    private fun myTaste(memberId: String?): String {
        if (memberId == null) return "로그인하지 않은 고객이라 취향 기록이 없어요. 로그인하면 담은 상품으로 취향을 알려 줄 수 있다고 안내하세요."
        val liked = bookmarks?.bookmarks(memberId).orEmpty()
        val inCart = carts?.cart(memberId)?.lines?.map { it.product }.orEmpty()
        val reviewed = reviewers?.reviewsOf(memberId)?.map { it.product }.orEmpty()
        val all = (liked + inCart + reviewed).distinctBy { it.id }
        if (all.isEmpty()) return "아직 담거나 리뷰한 상품이 없어요. 좋아하는 분위기를 물어보세요."

        fun top(values: List<String>, n: Int = 4) =
            values.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(n).joinToString(", ") { "${it.key} ${it.value}" }
        val prices = all.mapNotNull { it.price?.krw }.sorted()
        return listOfNotNull(
            "기록: 북마크 ${liked.size}개, 장바구니 ${inCart.size}개, 리뷰한 상품 ${reviewed.size}개 (겹친 것 빼고 ${all.size}개)",
            "자주 고른 품목: ${top(all.map { it.category.name })}",
            top(all.flatMap { it.attributes.styles }).takeIf { it.isNotEmpty() }?.let { "스타일: $it" },
            top(all.flatMap { p -> p.attributes.colors.map { it.base } }).takeIf { it.isNotEmpty() }?.let { "색: $it" },
            top(all.flatMap { it.attributes.materials }).takeIf { it.isNotEmpty() }?.let { "소재: $it" },
            prices.takeIf { it.isNotEmpty() }?.let { "가격: 보통 %,d원 (%,d ~ %,d원)".format(it[it.size / 2], it.first(), it.last()) },
            "최근 담은 상품: " + (liked + inCart).take(3).joinToString(" / ") { it.name.take(40) },
        ).joinToString("\n")
    }

    /** 고객이 올린 내 방 사진 분석 (스타일·색·소재, 사진 속 가구). 상품이 내 방과 어울리는지 말할 때 쓴다 */
    private fun myRoom(analysisId: String?): String {
        val reader = analyses
        if (analysisId == null || reader == null) return "고객이 아직 내 방 사진을 올리지 않았어요. 필요하면 '내 집 꾸미기'에서 사진을 올리면 내 방 기준으로 봐 드린다고 안내하세요."
        val profile = runCatching { reader.get(analysisId).profile() }.getOrNull()
            ?: return "내 방 사진 분석이 아직 끝나지 않았거나 없어요."
        val room = profile.furniture.filter { it.source != "mood" }
        val mood = profile.furniture.filter { it.source == "mood" }
        return listOfNotNull(
            profile.styles.takeIf { it.isNotEmpty() }?.let { "방 스타일: ${it.joinToString(", ")}" },
            profile.colors.takeIf { it.isNotEmpty() }?.let { "주된 색: ${it.joinToString(", ")}" },
            profile.accentColors.takeIf { it.isNotEmpty() }?.let { "포인트 색: ${it.joinToString(", ")}" },
            profile.materials.takeIf { it.isNotEmpty() }?.let { "소재: ${it.joinToString(", ")}" },
            room.takeIf { it.isNotEmpty() }?.let { f -> "지금 방에 있는 가구: " + f.joinToString(", ") { "${it.category}(${(it.colors + it.materials).joinToString("/")})" } },
            mood.takeIf { it.isNotEmpty() }?.let { f -> "추구미 사진 속 가구: " + f.joinToString(", ") { it.category } },
        ).joinToString("\n").ifBlank { "분석 결과에 읽은 내용이 없어요." }
    }

    /** 도구 결과 한 줄: 모델이 [[ID]] 로 다시 적을 수 있게 ID 를 앞에 */
    fun line(p: Product): String {
        val a = p.attributes
        return listOfNotNull(
            "[[${p.id.value}]] ${p.name}",
            "품목 ${p.category.name}",
            p.price?.let { "가격 %,d원".format(it.krw) },
            a.brand?.let { "브랜드 $it" },
            a.styles.takeIf { it.isNotEmpty() }?.let { "스타일 ${it.joinToString(",")}" },
            a.colors.takeIf { it.isNotEmpty() }?.let { c -> "색 ${c.joinToString(",") { it.name }}" },
            a.materials.takeIf { it.isNotEmpty() }?.let { "소재 ${it.joinToString(",")}" },
            "리뷰 %,d".format(p.popularity()),
        ).joinToString(" | ")
    }

    companion object {
        const val SEARCH = "search_products"
        const val DETAIL = "product_detail"
        const val MATCHING = "matching_items"
        const val TRENDING = "trending"
        const val MY_TASTE = "my_taste"
        const val MY_ROOM = "my_room"

        fun obj(vararg props: Pair<String, Map<String, Any?>>, required: List<String> = emptyList()) =
            mapOf("type" to "object", "properties" to props.toMap(), "required" to required)

        fun str(description: String) = mapOf("type" to "string", "description" to description)
        fun num(description: String) = mapOf("type" to "integer", "description" to description)

        val SPECS = listOf(
            ToolSpec(
                SEARCH,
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
            ToolSpec(DETAIL, "상품 하나의 정보", obj("item_id" to str("상품 ID"), required = listOf("item_id"))),
            ToolSpec(
                MATCHING,
                "기준 상품과 어울리는 다른 품목 상품 (예: 식탁 → 의자·식기). 서비스의 어울림 추천을 그대로 쓴다",
                obj("item_id" to str("기준 상품 ID"), required = listOf("item_id")),
            ),
            ToolSpec(TRENDING, "최근 7일 많이 담는 상품 순위", obj("limit" to num("개수 (1~10)"))),
            ToolSpec(
                MY_TASTE,
                "로그인 고객의 취향 요약: 담은 상품·리뷰한 상품의 품목·스타일·색·소재·가격대. '내 취향' 질문이나 취향 맞춤 추천 전에 쓴다",
                obj(),
            ),
            ToolSpec(
                MY_ROOM,
                "고객이 올린 내 방 사진의 분석 (스타일·색·소재·사진 속 가구). 상품이 내 방과 어울리는지 말하기 전에 쓴다",
                obj(),
            ),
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
