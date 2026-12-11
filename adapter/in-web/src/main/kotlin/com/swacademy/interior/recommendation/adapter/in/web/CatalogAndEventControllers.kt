package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.CountProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ExportDayQuery
import com.swacademy.interior.recommendation.application.port.`in`.ExportInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ProductSpecUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecordInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.InteractionType
import com.swacademy.interior.recommendation.domain.PriceRange
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductSpec
import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.time.LocalDate

/** 화면에서 기준 상품을 고르기 위한 조회 */
@RestController
@RequestMapping("/api/v1")
class CatalogController(
    private val browseCatalog: BrowseCatalogUseCase,
    /** 상세 화면의 크기·수납·조립 (스펙을 뽑은 상품만) */
    private val specs: ProductSpecUseCase,
    private val countProducts: CountProductsUseCase,
) {
    /**
     * 목록 화면의 "전체 N개": GET /products 와 같은 조건(품목·가격·검색어·브랜드·태그)에 맞는 상품 수.
     * 필터를 고를 때마다 화면이 다시 묻는다
     */
    @GetMapping("/products/count")
    fun count(
        @RequestParam(required = false) query: String?,
        @RequestParam(required = false) category: String?,
        @RequestParam(required = false) categories: String?,
        @RequestParam(required = false) minPrice: Long?,
        @RequestParam(required = false) maxPrice: Long?,
        @RequestParam(required = false) brand: String?,
        @RequestParam(required = false) tag: String?,
    ): ProductCountResponse {
        val picked = (listOfNotNull(category) + categories.orEmpty().split("|"))
            .map { it.trim() }.filter { it.isNotEmpty() }.map(::Category).toSet()
        val count = countProducts.count(
            SearchProductsQuery(keyword = query, categories = picked, price = PriceRange(minPrice, maxPrice), brand = brand, tag = tag)
        )
        return ProductCountResponse(count)
    }

    @GetMapping("/products")
    fun search(
        @RequestParam(required = false) query: String?,
        /** 품목 하나 (?category=Beds) */
        @RequestParam(required = false) category: String?,
        /** 여러 품목을 한 번에: | 로 잇는다 (?categories=Tables|Chairs). 품목 이름에 쉼표가 있어서(Cups, Mugs, & Saucers) 쉼표로 나누지 않는다 */
        @RequestParam(required = false) categories: String?,
        @RequestParam(defaultValue = "20") limit: Int,
        @RequestParam(defaultValue = "0") offset: Int,
        /** recommended(기본, 로그인 회원 취향) / popular / price_asc / price_desc */
        @RequestParam(required = false) sort: String?,
        /** 가격대 (원, 양 끝 포함) */
        @RequestParam(required = false) minPrice: Long?,
        @RequestParam(required = false) maxPrice: Long?,
        /** 브랜드 페이지 (?brand=Zinus) */
        @RequestParam(required = false) brand: String?,
        /** 태그 페이지 (?tag=Contemporary): 스타일·마감·색상·소재 */
        @RequestParam(required = false) tag: String?,
        @AuthenticationPrincipal principal: MemberPrincipal?,
    ): List<ProductSummaryResponse> {
        val picked = (listOfNotNull(category) + categories.orEmpty().split("|"))
            .map { it.trim() }.filter { it.isNotEmpty() }.map(::Category).toSet()
        val search = SearchProductsQuery(
            keyword = query,
            categories = picked,
            limit = limit,
            offset = offset,
            price = PriceRange(minPrice, maxPrice),
            sort = CatalogSort.of(sort),
            memberId = principal?.memberId,
            brand = brand,
            tag = tag,
        )
        return browseCatalog.search(search).map { it.toSummary() }
    }

    /** 상품 상세 화면 */
    @GetMapping("/products/{itemId}")
    fun product(@PathVariable itemId: String): ProductDetailResponse {
        val product = browseCatalog.product(ProductId(itemId))
        return product.toDetail(specs.specsOf(listOf(product.id))[product.id])
    }

    @GetMapping("/categories/anchors")
    fun anchorCategories(): List<String> = browseCatalog.anchorCategories().map { it.name }
}

data class ProductCountResponse(val count: Long)

data class ProductSummaryResponse(
    val itemId: String,
    val name: String,
    val category: String,
    val imageUrl: String?,
    val reviewCount: Int,
    /** 아마존 전체 평점 수 (화면 표시용) */
    val ratingCount: Int,
    val styles: Set<String>,
    val colors: Set<String>,
    val brand: String? = null,
    /** 품목 안 가격대 (BUDGET ~ LUXURY). 모르면 null */
    val priceTier: String? = null,
    /** 판매가 (시연용 원화). 모르면 null */
    val priceKrw: Int? = null,
    val priceEstimated: Boolean = false,
)

data class ProductDetailResponse(
    val itemId: String,
    val name: String,
    val category: String,
    val imageUrl: String?,
    /** 아마존 전체 평점 수 (화면 표시용) */
    val ratingCount: Int,
    /** 품목 안 가격대. 가격을 모르면 null */
    val priceTier: String?,
    val brand: String?,
    val styles: Set<String>,
    val colors: Set<String>,
    val materials: Set<String>,
    val finishes: Set<String>,
    /** 누구를 위한 상품인지: ADULT / KIDS / BABY */
    val audience: String,
    val priceKrw: Int? = null,
    val priceEstimated: Boolean = false,
    /** 상품 설명에서 뽑은 크기·수납·조립. 스펙이 없는 상품은 null */
    val spec: ProductSpecResponse? = null,
)

/** 상세 화면용 스펙 (모르는 값은 null) */
data class ProductSpecResponse(
    val widthCm: Int?,
    val depthCm: Int?,
    val heightCm: Int?,
    val drawers: Int?,
    val shelves: Int?,
    val doors: Int?,
    val seats: Int?,
    /** none(완제품) / easy / hard */
    val assembly: String?,
)

fun ProductSpec.toResponse() = ProductSpecResponse(widthCm, depthCm, heightCm, drawers, shelves, doors, seats, assembly)

fun Product.toDetail(spec: ProductSpec? = null) = ProductDetailResponse(
    itemId = id.value,
    name = name,
    category = category.name,
    imageUrl = imageUrl,
    ratingCount = popularity(),
    priceTier = attributes.priceTier?.name,
    brand = attributes.brand,
    styles = attributes.styles,
    colors = attributes.colors.map { it.name }.toSet(),
    materials = attributes.materials,
    finishes = attributes.finishes,
    audience = audience.name,
    priceKrw = price?.krw,
    priceEstimated = price?.estimated ?: false,
    spec = spec?.toResponse(),
)

fun Product.toSummary() = ProductSummaryResponse(
    itemId = id.value,
    name = name,
    category = category.name,
    imageUrl = imageUrl,
    reviewCount = reviewCount,
    ratingCount = popularity(),
    styles = attributes.styles,
    colors = attributes.colors.map { it.name }.toSet(),
    brand = attributes.brand,
    priceTier = attributes.priceTier?.name,
    priceKrw = price?.krw,
    priceEstimated = price?.estimated ?: false,
)

/** 추천에 대한 사용자 행동(노출·클릭·저장) 기록. 화면이 모아서 한 번에 보낸다 */
@RestController
@RequestMapping("/api/v1/events")
class InteractionEventController(
    private val recordInteractions: RecordInteractionsUseCase,
) {
    @PostMapping
    fun record(
        @Valid @RequestBody request: InteractionBatchRequest,
        @AuthenticationPrincipal principal: MemberPrincipal?,
    ): ResponseEntity<Map<String, Int>> {
        // 로그인했으면 화면이 보낸 userId 대신 서버가 아는 회원 가명 키로 기록한다 (화면 값을 믿지 않음)
        val userId = principal?.interactionKey()
        val saved = recordInteractions.record(request.events.map { it.toDomain(userId) })
        return ResponseEntity.accepted().body(mapOf("received" to request.events.size, "saved" to saved))
    }
}

data class InteractionBatchRequest(
    @field:Size(min = 1, max = 200) @field:Valid val events: List<InteractionEventRequest>,
)

data class InteractionEventRequest(
    @field:NotBlank val eventId: String,
    /** impression, click, save */
    @field:NotBlank val eventType: String,
    val occurredAt: Instant,
    @field:NotBlank val userId: String,
    @field:NotBlank val sessionId: String,
    @field:NotBlank val recommendationId: String,
    @field:NotBlank val itemId: String,
    val anchorItemId: String? = null,
    @field:Min(1) val position: Int,
    @field:NotBlank val surface: String,
    @field:NotBlank val modelVersion: String,
    val context: Map<String, String> = emptyMap(),
) {
    fun toDomain(userIdOverride: String? = null) = InteractionEvent(
        eventId = eventId,
        type = InteractionType.valueOf(eventType.uppercase()),
        occurredAt = occurredAt,
        userId = userIdOverride ?: userId,
        sessionId = sessionId,
        recommendationId = recommendationId,
        itemId = ProductId(itemId),
        anchorItemId = anchorItemId?.let(::ProductId),
        position = position,
        surface = surface,
        modelVersion = modelVersion,
        context = context,
    )
}

/**
 * 재학습 배치용 내부 API: 하루(UTC)치 행동 기록을 팀 공통 약속 ③ 형식으로.
 * 파이썬(export_events.py)이 받아 logs/interior/{date}.jsonl 로 저장한다.
 * 워커 내부 API와 같이 /internal 아래에 둔다 (외부 공개 시 막을 경로)
 */
@RestController
@RequestMapping("/internal/interaction-events")
class InteractionExportController(
    private val exportInteractions: ExportInteractionsUseCase,
) {
    @GetMapping
    fun exportDay(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate): List<InteractionEventRecord> =
        exportInteractions.exportDay(ExportDayQuery(date)).map { it.toRecord() }
}

/** 팀 공통 약속 ③ 행동 로그 한 줄 */
data class InteractionEventRecord(
    val eventId: String,
    val eventType: String,
    val occurredAt: Instant,
    val domain: String,
    val userId: String,
    val sessionId: String,
    val recommendationId: String,
    val itemId: String,
    val anchorItemId: String?,
    val position: Int,
    val surface: String,
    val modelVersion: String,
    val context: Map<String, String>,
)

fun InteractionEvent.toRecord() = InteractionEventRecord(
    eventId = eventId,
    eventType = type.name.lowercase(),
    occurredAt = occurredAt,
    domain = "interior",
    userId = userId,
    sessionId = sessionId,
    recommendationId = recommendationId,
    itemId = itemId.value,
    anchorItemId = anchorItemId?.value,
    position = position,
    surface = surface,
    modelVersion = modelVersion,
    context = context,
)
