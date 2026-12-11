package com.swacademy.interior.assistant.application.service

import com.swacademy.interior.assistant.application.port.out.LlmBlock
import com.swacademy.interior.assistant.application.port.out.ToolSpec
import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.assistant.domain.ShoppingCriteria
import com.swacademy.interior.guide.application.port.`in`.ServiceGuideUseCase
import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ProductSpecUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ProductDescriptionUseCase
import com.swacademy.interior.recommendation.domain.AlternativeDirection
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
import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.analysis.application.port.`in`.MySpaceUseCase
import com.swacademy.interior.analysis.domain.TasteAspect
import com.swacademy.interior.analysis.domain.TasteTag
import com.swacademy.interior.board.application.port.`in`.ComparePhotoCommand
import com.swacademy.interior.board.application.port.`in`.CompareTasteUseCase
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
    private val specs: ProductSpecUseCase? = null,
    private val descriptions: ProductDescriptionUseCase? = null,
    /** 서비스 이용 안내서 (사용법 질문의 근거) */
    private val guide: ServiceGuideUseCase? = null,
    /** 회원이 저장한 내 공간 ("내 침실에 어울리는…"처럼 이름으로 고르게) */
    private val spaces: MySpaceUseCase? = null,
    /** 취향 보드 ↔ 내 공간 비교 */
    private val taste: CompareTasteUseCase? = null,
) {
    /** 지금 화면을 설명하는 안내 (도우미 안내문에 짧게 넣는다) */
    fun pageGuide(page: String?): String? =
        page?.let { guide?.forPage(it) }?.takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.title}: ${it.body.replace("\n", " ").take(400)}" }

    fun categories(): List<Category> = catalog.anchorCategories()

    /**
     * @param analysisId 이 브라우저에서 마지막으로 본 내 방 분석 (있으면 어울림·내 방 도구가 그 방을 기준으로)
     * @param criteria 도우미가 세운 상황 기준. 피할 것에 걸리는 상품은 모든 도구 결과에서 빠진다
     */
    fun run(
        call: LlmBlock.ToolCall,
        memberId: String?,
        seen: MutableMap<String, Product>,
        analysisId: String? = null,
        criteria: ShoppingCriteria = ShoppingCriteria.NONE,
    ): String {
        val input = call.input
        return when (call.name) {
            SEARCH -> {
                val category = input.str("category")?.let(::Category)?.takeIf { it in catalog.anchorCategories() }
                val limit = (input.int("limit") ?: 6).coerceIn(1, 10)
                val found = catalog.search(
                    SearchProductsQuery(
                        keyword = input.str("query"),
                        categories = setOfNotNull(category),
                        // 피할 것으로 빠질 몫까지 넉넉히 가져온다
                        limit = if (criteria.hasAvoid()) limit * 3 else limit,
                        price = PriceRange(input.long("min_price"), input.long("max_price")),
                        sort = CatalogSort.of(input.str("sort")),
                        memberId = memberId,
                        tag = input.str("tag"),
                    ),
                )
                val products = found.filter(criteria::allows).take(limit)
                val dropped = dropNote(found.size - found.count(criteria::allows), criteria)
                if (products.isEmpty()) "조건에 맞는 상품이 없어요. 조건(가격·태그·검색어)을 넓혀 다시 찾아보세요.$dropped"
                else {
                    val specOf = specMap(products)
                    products.onEach { seen[it.id.value] = it }.joinToString("\n") { line(it, specOf[it.id]) } + dropped
                }
            }
            DETAIL -> {
                val product = catalog.product(ProductId(input.str("item_id") ?: return "item_id 가 필요해요"))
                seen[product.id.value] = product
                val spec = specMap(listOf(product))[product.id]
                listOfNotNull(
                    line(product, spec),
                    spec?.highlights?.takeIf { it.isNotEmpty() }?.let { "특징: ${it.joinToString(" / ")}" },
                    descriptions?.description(product.id)?.let { "설명(영어, 리뷰 정리 포함): ${it.take(900)}" },
                    descriptions?.reviews(product.id)?.let { "실제 리뷰 문장: ${it.take(900)}" },
                    criteria.violation(product)?.let { "주의: 고객 기준의 피할 것에 걸려요 ($it). 이 상품은 추천하지 마세요." },
                ).joinToString("\n")
            }
            ALTERNATIVES -> alternatives(input, seen, criteria)
            DESCRIBED -> {
                val finder = descriptions ?: return "설명 글 검색을 쓸 수 없어요. search_products 로 찾으세요."
                val query = input.str("query") ?: return "query 가 필요해요"
                val category = input.str("category")?.let(::Category)?.takeIf { it in catalog.anchorCategories() }
                val limit = (input.int("limit") ?: 6).coerceIn(1, 10)
                val all = finder.search(query, setOfNotNull(category), if (criteria.hasAvoid()) (limit * 3).coerceAtMost(20) else limit)
                val found = all.filter { criteria.allows(it.product) }.take(limit)
                val dropped = dropNote(all.count { !criteria.allows(it.product) }, criteria)
                if (found.isEmpty()) "설명 글·리뷰에서 '$query' 에 맞는 상품을 못 찾았어요. 낱말을 바꾸거나 search_products 로 찾으세요.$dropped"
                else {
                    val specOf = specMap(found.map { it.product })
                    found.joinToString("\n") { d ->
                        seen[d.product.id.value] = d.product
                        listOfNotNull(
                            line(d.product, specOf[d.product.id]),
                            "근거: ${d.snippet}",
                            d.reviewEvidence?.let { "리뷰: $it" },
                        ).joinToString(" | ")
                    } + dropped
                }
            }
            MATCHING -> {
                val id = input.str("item_id") ?: return "item_id 가 필요해요"
                val recommendation = compatible.recommend(RecommendCommand(ProductId(id), topN = 3, analysisId = analysisId, memberId = memberId))
                seen[recommendation.anchor.id.value] = recommendation.anchor
                val groups = recommendation.groups.map { g -> g.category to g.items.map { it.product }.filter(criteria::allows) }.filter { it.second.isNotEmpty() }
                if (groups.isEmpty()) "함께 추천할 품목이 없어요."
                else groups.joinToString("\n\n") { (category, items) ->
                    "## ${category.name}\n" + items.joinToString("\n") { item -> seen[item.id.value] = item; line(item) }
                }
            }
            TRENDING -> {
                val list = trending.trending(TrendingQuery(limit = (input.int("limit") ?: 8).coerceIn(1, 10)))
                if (list.isEmpty()) "아직 인기 순위가 없어요."
                else list.mapIndexed { i, t -> i to t.product }.filter { criteria.allows(it.second) }
                    .joinToString("\n") { (i, p) -> seen[p.id.value] = p; "${i + 1}위 · ${line(p)}" }
                    .ifEmpty { "인기 상품이 모두 고객 기준의 피할 것에 걸려요." }
            }
            SERVICE_HELP -> {
                val finder = guide ?: return "안내서를 쓸 수 없어요. 문의 메일(roomate.service@gmail.com)을 안내하세요."
                val found = finder.search(input.str("query") ?: return "query 가 필요해요")
                if (found.isEmpty()) "안내서에 이 질문에 맞는 내용이 없어요. 짐작해서 답하지 말고, 모른다고 말한 뒤 문의 메일(roomate.service@gmail.com)을 안내하세요."
                else "안내서에서 찾은 내용 (이것만 근거로 답하세요):\n" + found.joinToString("\n\n") { "## ${it.title}\n${it.body}" }
            }
            MY_TASTE -> myTaste(memberId)
            MY_SPACES -> mySpaces(memberId)
            MY_ROOM -> myRoom(spaceAnalysis(memberId, input.str("space")) ?: analysisId, input.str("space"))
            COMPARE_TASTE -> compareTaste(memberId, input.str("board_id"), input.str("photo_id"), input.str("space"))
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

    /** 로그인 회원이 저장한 내 공간 목록 (이름 · 공간 종류 · 쓰는 사람) */
    private fun mySpaces(memberId: String?): String {
        if (memberId == null) return "로그인하지 않은 고객이라 저장한 공간이 없어요. 로그인하고 결과 화면에서 [내 공간에 저장]을 누르면 공간마다 물어볼 수 있다고 안내하세요."
        val list = spaces?.list(memberId).orEmpty()
        if (list.isEmpty()) return "저장한 공간이 없어요. 공간 사진으로 추천받은 뒤 결과 화면에서 [내 공간에 저장]을 누르면 된다고 안내하세요."
        return "저장한 공간 (my_room 에 space 로 이름을 넣으면 그 공간을 본다):\n" + list.joinToString("\n") { s ->
            "- " + listOfNotNull(s.name, s.space?.label, s.audience?.let { AUDIENCE_LABEL[it] }).joinToString(" · ")
        }
    }

    /**
     * 마음에 드는 사진 ↔ 내 공간 비교. 사진(board_id + photo_id)을 주면 그 한 장과, 없으면 내가 모아 둔 스타일 사진들과 견준다.
     * 공간은 이름으로 고르고(하나뿐이면 그것), 모르겠으면 목록을 돌려줘 모델이 묻게 한다.
     * 결과의 '채우면 좋을 품목'은 category 를 그대로 search_products 에 넣을 수 있게 영어 품목 이름으로 준다
     */
    private fun compareTaste(memberId: String?, boardId: String?, photoId: String?, spaceName: String?): String {
        if (memberId == null) return "로그인하지 않은 고객이라 내 공간이 없어요. 로그인하고 내 공간을 저장하면 사진과 견줘 드린다고 안내하세요."
        val compare = taste ?: return "취향 비교를 쓸 수 없어요."
        val spaceList = spaces?.list(memberId).orEmpty()
        if (spaceList.isEmpty()) return "저장한 내 공간이 없어요. 마이페이지 '내 공간'에 공간 사진을 올리면 마음에 드는 사진과 견줘 드린다고 안내하세요."
        val space = pickByName(spaceList, spaceName) { it.name }
            ?: spaceName?.let { n -> spaceList.firstOrNull { s -> s.space?.label?.let { n.contains(it) } == true } }
            ?: return "어느 공간과 견줄지 모르겠어요. ask_user 로 고르게 하세요. 공간: " + spaceList.joinToString(", ") { it.name }

        val single = boardId != null && photoId != null
        val result = if (single) compare.comparePhoto(ComparePhotoCommand(memberId, boardId!!, photoId!!, space.id))
        else compare.compareCollected(memberId, space.id)
        val what = if (single) "고른 사진" else "모아 둔 스타일 사진"
        val gap = result.gap ?: return "$what 과(와) '${space.name}'을(를) 아직 견줄 수 없어요: ${result.notReady?.message}"
        fun tags(list: List<TasteTag>) = list.joinToString(", ") { "${ASPECT_LABEL[it.aspect]} ${it.value}" + (if (!single && it.count > 0) "(${it.count}장)" else "") }
        return listOfNotNull(
            "$what" + (if (single) "" else " ${gap.photoCount}장") + " ↔ 내 공간 '${space.name}'" + (space.space?.let { " (${it.label})" } ?: ""),
            "맞는 정도: ${gap.matchPercent}% (사진 속 스타일·색·소재 중 내 공간에도 있는 몫)",
            gap.shared.takeIf { it.isNotEmpty() }?.let { "잘 맞는 점: ${tags(it)}" },
            gap.missing.takeIf { it.isNotEmpty() }?.let { "사진엔 있는데 내 공간엔 없는 것: ${tags(it)}" },
            gap.roomOnly.takeIf { it.isNotEmpty() }?.let { "내 공간에만 있는 것 (사진 느낌과 어긋날 수 있음): ${tags(it)}" },
            gap.suggestions.takeIf { it.isNotEmpty() }?.let { list ->
                "채우면 좋을 품목 (category 를 그대로 search_products 에, 소재·색은 tag 로):\n" + list.joinToString("\n") { s ->
                    val look = listOfNotNull(
                        s.materials.takeIf { it.isNotEmpty() }?.let { "소재 ${it.joinToString("/")}" },
                        s.colors.takeIf { it.isNotEmpty() }?.let { "색 ${it.joinToString("/")}" },
                    )
                    "- ${s.category}" + (if (look.isEmpty()) "" else " (${look.joinToString(", ")})")
                }
            } ?: "채울 품목: 사진 속 가구는 이미 내 공간에 있어요. 모자란 색·소재를 소품으로 채우는 쪽을 제안하세요.",
            result.pendingPhotos.takeIf { it > 0 }?.let { "(아직 읽는 중인 사진 ${it}장은 빠졌어요)" },
        ).joinToString("\n")
    }

    /** 이름이 같거나 들어 있는 것, 이름이 없고 하나뿐이면 그것 */
    private fun <T> pickByName(list: List<T>, name: String?, nameOf: (T) -> String): T? {
        if (name == null) return list.singleOrNull()
        return list.firstOrNull { nameOf(it) == name } ?: list.firstOrNull { nameOf(it).contains(name) || name.contains(nameOf(it)) }
    }

    /** 이름으로 고른 내 공간의 분석 (정확히 같거나, 이름에 들어 있거나, 공간 종류 이름이 같은 것 중 최근 것) */
    private fun spaceAnalysis(memberId: String?, name: String?): String? {
        if (memberId == null || name == null) return null
        val list = spaces?.list(memberId).orEmpty()
        val found = list.firstOrNull { it.name == name }
            ?: list.firstOrNull { it.name.contains(name) || name.contains(it.name) }
            ?: list.firstOrNull { s -> s.space?.label?.let { name.contains(it) } == true }
        return found?.analysisId
    }

    /** 고객의 공간 사진 분석 (공간 종류, 스타일·색·소재, 사진 속 가구). 상품이 그 공간과 어울리는지 말할 때 쓴다 */
    private fun myRoom(analysisId: String?, askedSpace: String? = null): String {
        val reader = analyses
        if (analysisId == null || reader == null) {
            return if (askedSpace != null) "'$askedSpace'(이)라는 저장한 공간을 찾지 못했어요. my_spaces 로 이름을 확인하세요."
            else "고객이 아직 내 방 사진을 올리지 않았어요. 필요하면 '내 집 꾸미기'에서 사진을 올리면 내 방 기준으로 봐 드린다고 안내하세요."
        }
        val analysis = runCatching { reader.get(analysisId) }.getOrNull()
        val profile = analysis?.profile()
            ?: return "내 방 사진 분석이 아직 끝나지 않았거나 없어요."
        val room = profile.furniture.filter { it.source != "mood" }
        val mood = profile.furniture.filter { it.source == "mood" }
        return listOfNotNull(
            analysis.space?.let { "공간: ${it.label}" + (analysis.audience?.let { a -> " (${AUDIENCE_LABEL[a]})" } ?: "") },
            profile.styles.takeIf { it.isNotEmpty() }?.let { "방 스타일: ${it.joinToString(", ")}" },
            profile.colors.takeIf { it.isNotEmpty() }?.let { "주된 색: ${it.joinToString(", ")}" },
            profile.accentColors.takeIf { it.isNotEmpty() }?.let { "포인트 색: ${it.joinToString(", ")}" },
            profile.materials.takeIf { it.isNotEmpty() }?.let { "소재: ${it.joinToString(", ")}" },
            room.takeIf { it.isNotEmpty() }?.let { f -> "지금 방에 있는 가구: " + f.joinToString(", ") { "${it.category}(${(it.colors + it.materials).joinToString("/")})" } },
            mood.takeIf { it.isNotEmpty() }?.let { f -> "원하는 스타일 사진 속 가구: " + f.joinToString(", ") { it.category } },
        ).joinToString("\n").ifBlank { "분석 결과에 읽은 내용이 없어요." }
    }

    private fun specMap(products: List<Product>) = specs?.specsOf(products.map { it.id }).orEmpty()

    /** 기준 상품에서 한 방향으로 나은 후보 (서버가 스펙 숫자로 확인한 것만) */
    private fun alternatives(input: Map<String, Any?>, seen: MutableMap<String, Product>, criteria: ShoppingCriteria): String {
        val finder = specs ?: return "다른 후보 찾기를 쓸 수 없어요. search_products 로 찾으세요."
        val id = input.str("product_id") ?: return "product_id 가 필요해요"
        val direction = AlternativeDirection.of(input.str("direction"))
            ?: return "direction 은 ${AlternativeDirection.entries.joinToString(", ") { it.name.lowercase() }} 중 하나예요"
        val result = finder.alternatives(ProductId(id), direction, limit = if (criteria.hasAvoid()) 10 else 5)
        seen[result.base.id.value] = result.base
        val head = "기준 상품: ${line(result.base, result.baseSpec)}"
        val items = result.items.filter { criteria.allows(it.product) }.take(5)
        val dropped = dropNote(result.items.size - result.items.count { criteria.allows(it.product) }, criteria)
        if (!result.comparable) {
            return "$head\n이 상품은 '${direction.label}' 쪽을 비교할 정보(스펙)가 없어요. 짐작해서 고르지 말고, 고객에게 정보가 부족하다고 말한 뒤 다른 기준을 제안하세요."
        }
        if (items.isEmpty()) return "$head\n같은 품목에서 '${direction.label}' 후보가 없어요. 고객에게 그대로 알리세요.$dropped"
        return head + "\n'${direction.label}' 후보 (이 목록에서만 고르세요. 이유에는 '차이'를 그대로 쓰세요):\n" +
            items.joinToString("\n") { a ->
                seen[a.product.id.value] = a.product
                "${line(a.product, a.spec)} | 차이: ${a.difference}"
            } + dropped
    }

    /** 피할 것으로 뺀 상품이 있으면 모델에게 알리는 꼬리말 */
    private fun dropNote(count: Int, criteria: ShoppingCriteria): String =
        if (count <= 0) "" else "\n(고객 기준의 피할 것(${(criteria.avoidMaterials + criteria.avoidWords).joinToString(", ")})에 걸린 상품 ${count}개는 뺐어요)"

    /** 도구 결과 한 줄: 모델이 [[ID]] 로 다시 적을 수 있게 ID 를 앞에 */
    fun line(p: Product, spec: com.swacademy.interior.recommendation.domain.ProductSpec? = null): String {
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
            spec?.summary()?.takeIf { it.isNotEmpty() }?.let { "스펙 $it" },
        ).joinToString(" | ")
    }

    companion object {
        const val SEARCH = "search_products"
        const val DETAIL = "product_detail"
        const val MATCHING = "matching_items"
        const val TRENDING = "trending"
        const val MY_TASTE = "my_taste"
        const val MY_ROOM = "my_room"
        const val MY_SPACES = "my_spaces"
        const val COMPARE_TASTE = "compare_taste"
        private val ASPECT_LABEL = mapOf(TasteAspect.STYLE to "스타일", TasteAspect.COLOR to "색", TasteAspect.MATERIAL to "소재")
        private val AUDIENCE_LABEL = mapOf(Audience.ADULT to "어른", Audience.KIDS to "아이", Audience.BABY to "아기")
        const val ALTERNATIVES = "find_alternatives"
        const val DESCRIBED = "search_by_description"
        const val SERVICE_HELP = "service_help"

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
                DESCRIBED,
                "상품 설명 글과 실제 구매자 리뷰 문장에서 찾는다. 품목·가격·태그로 못 거르는 상황·쓰임새 질문에 쓴다 " +
                    "(예: 고양이 → \"cat scratch fur\", 좁은 원룸 → \"small apartment compact\", 조용한 → \"quiet squeak\", 습한 방 → \"humid mold\"). " +
                    "결과의 '근거'는 설명 글에서, '리뷰'는 실제 구매자 리뷰에서 찾은 문장이다 (★는 그 리뷰의 별점. 낮은 별점은 단점 근거)",
                obj(
                    "query" to str("영어 낱말 2~6개 (고객 말을 영어로 바꿔서)"),
                    "category" to str("품목 영어 이름 (선택)"),
                    "limit" to num("개수 (1~10, 기본 6)"),
                    required = listOf("query"),
                ),
            ),
            ToolSpec(
                ALTERNATIVES,
                "기준 상품과 같은 품목에서 한 방향으로 '확실히' 나은 후보. 서버가 가격·스펙 숫자로 확인한 것만, 실제 차이와 함께 준다. " +
                    "'더 저렴한', '수납 넉넉한', '더 밝은 색', '더 작은' 같은 이어 묻기에는 search_products 대신 반드시 이것을 쓴다",
                obj(
                    "product_id" to str("기준 상품 ID (방금 본 상품)"),
                    "direction" to mapOf(
                        "type" to "string",
                        "enum" to AlternativeDirection.entries.map { it.name.lowercase() },
                        "description" to "cheaper 더 저렴 · more_storage 수납 많은 · lighter 밝은 색 · darker 어두운 색 · smaller 작은 · bigger 큰 · easier_assembly 조립 쉬운",
                    ),
                    required = listOf("product_id", "direction"),
                ),
            ),
            ToolSpec(
                SERVICE_HELP,
                "룸메이트 서비스 사용법 안내서에서 찾는다. \"이 화면 어떻게 써요?\", \"배송은 어떻게 돼요?\", \"보드가 뭐예요?\"처럼 상품이 아니라 서비스 이용 방법을 물을 때 쓴다",
                obj("query" to str("고객 질문 (한국어 그대로)"), required = listOf("query")),
            ),
            ToolSpec(
                MY_TASTE,
                "로그인 고객의 취향 요약: 담은 상품·리뷰한 상품의 품목·스타일·색·소재·가격대. '내 취향' 질문이나 취향 맞춤 추천 전에 쓴다",
                obj(),
            ),
            ToolSpec(
                MY_SPACES,
                "로그인 고객이 저장한 내 공간 목록 (이름·공간 종류·쓰는 사람). '내 침실', '아이 방'처럼 저장한 공간을 말하면 먼저 쓴다",
                obj(),
            ),
            ToolSpec(
                COMPARE_TASTE,
                "마음에 드는 사진과 고객의 내 공간 사진을 견준다: 맞는 정도 %, 잘 맞는 점, 사진엔 있는데 내 공간엔 없는 스타일·색·소재, 채우면 좋을 품목. " +
                    "'이 사진처럼 내 침실 꾸미려면?', '내 취향처럼 꾸미려면 뭐가 필요해?'에 쓴다. 고객 말에 (사진 보드ID/사진ID)가 있으면 board_id·photo_id 로 넣고, " +
                    "없으면 비워서 고객이 모아 둔 스타일 사진들과 견준다",
                obj(
                    "board_id" to str("사진이 붙은 보드 ID (고객 말의 '사진 ' 뒤 / 앞부분)"),
                    "photo_id" to str("사진 ID (고객 말의 '사진 ' 뒤 / 뒷부분)"),
                    "space" to str("저장한 공간 이름 (예: 우리 집 침실). 하나뿐이면 비워도 된다"),
                ),
            ),
            ToolSpec(
                MY_ROOM,
                "고객의 공간 사진 분석 (공간 종류·스타일·색·소재·사진 속 가구). 상품이 그 공간과 어울리는지 말하기 전에 쓴다. " +
                    "저장한 공간을 말했으면 space 에 그 이름을, 아니면 비워서 마지막으로 본 공간을",
                obj("space" to str("저장한 공간 이름 (예: 우리 집 침실). 비우면 마지막으로 본 공간")),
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
