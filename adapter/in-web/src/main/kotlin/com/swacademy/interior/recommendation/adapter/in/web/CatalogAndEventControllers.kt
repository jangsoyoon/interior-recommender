package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.recommendation.application.port.`in`.BrowseCatalogUseCase
import com.swacademy.interior.recommendation.application.port.`in`.RecordInteractionsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SearchProductsQuery
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.InteractionType
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/** 화면에서 기준 상품을 고르기 위한 조회 */
@RestController
@RequestMapping("/api/v1")
class CatalogController(
    private val browseCatalog: BrowseCatalogUseCase,
) {
    @GetMapping("/products")
    fun search(
        @RequestParam(required = false) query: String?,
        @RequestParam(required = false) category: String?,
        @RequestParam(defaultValue = "20") limit: Int,
    ): List<ProductSummaryResponse> =
        browseCatalog.search(SearchProductsQuery(query, category?.let(::Category), limit)).map { it.toSummary() }

    @GetMapping("/categories/anchors")
    fun anchorCategories(): List<String> = browseCatalog.anchorCategories().map { it.name }
}

data class ProductSummaryResponse(
    val itemId: String,
    val name: String,
    val category: String,
    val imageUrl: String?,
    val reviewCount: Int,
    val styles: Set<String>,
    val colors: Set<String>,
)

fun Product.toSummary() = ProductSummaryResponse(
    itemId = id.value,
    name = name,
    category = category.name,
    imageUrl = imageUrl,
    reviewCount = reviewCount,
    styles = attributes.styles,
    colors = attributes.colors.map { it.name }.toSet(),
)

/** 추천에 대한 사용자 행동(노출·클릭·저장) 기록. 화면이 모아서 한 번에 보낸다 */
@RestController
@RequestMapping("/api/v1/events")
class InteractionEventController(
    private val recordInteractions: RecordInteractionsUseCase,
) {
    @PostMapping
    fun record(@Valid @RequestBody request: InteractionBatchRequest): ResponseEntity<Map<String, Int>> {
        val saved = recordInteractions.record(request.events.map { it.toDomain() })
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
    fun toDomain() = InteractionEvent(
        eventId = eventId,
        type = InteractionType.valueOf(eventType.uppercase()),
        occurredAt = occurredAt,
        userId = userId,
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
