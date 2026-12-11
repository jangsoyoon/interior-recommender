package com.swacademy.interior.shopping.adapter.`in`.web

import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.adapter.`in`.web.ProductSummaryResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.toSummary
import com.swacademy.interior.shopping.application.port.`in`.AddToCartCommand
import com.swacademy.interior.shopping.application.port.`in`.BookmarkUseCase
import com.swacademy.interior.shopping.application.port.`in`.CartUseCase
import com.swacademy.interior.shopping.application.port.`in`.CartView
import com.swacademy.interior.shopping.application.port.`in`.RankChange
import com.swacademy.interior.shopping.application.port.`in`.TrendingProduct
import com.swacademy.interior.shopping.application.port.`in`.TrendingProductsUseCase
import com.swacademy.interior.shopping.application.port.`in`.TrendingQuery
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.time.Instant

/** 내 장바구니 (로그인 필요: /api/v1/me 아래) */
@RestController
@RequestMapping("/api/v1/me/cart")
class CartController(
    private val carts: CartUseCase,
) {
    @GetMapping
    fun cart(@AuthenticationPrincipal me: MemberPrincipal): CartResponse = carts.cart(me.memberId).toResponse()

    /** 담기. 이미 있으면 수량을 늘린다 */
    @PostMapping("/items")
    fun add(@AuthenticationPrincipal me: MemberPrincipal, @Valid @RequestBody request: AddToCartRequest): CartResponse =
        carts.add(AddToCartCommand(me.memberId, request.itemId, request.quantity)).toResponse()

    @PatchMapping("/items/{itemId}")
    fun changeQuantity(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable itemId: String,
        @Valid @RequestBody request: QuantityRequest,
    ): CartResponse = carts.changeQuantity(me.memberId, itemId, request.quantity).toResponse()

    @DeleteMapping("/items/{itemId}")
    fun remove(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable itemId: String): CartResponse =
        carts.remove(me.memberId, itemId).toResponse()
}

/** 내 북마크 (로그인 필요) */
@RestController
@RequestMapping("/api/v1/me/bookmarks")
class BookmarkController(
    private val bookmarks: BookmarkUseCase,
) {
    @GetMapping
    fun bookmarks(@AuthenticationPrincipal me: MemberPrincipal): List<ProductSummaryResponse> =
        bookmarks.bookmarks(me.memberId).map { it.toSummary() }

    /** 목록 화면의 하트 표시: 이 상품들 중 북마크한 것. ?itemIds=A,B,C */
    @GetMapping("/check")
    fun check(@AuthenticationPrincipal me: MemberPrincipal, @RequestParam itemIds: List<String>): Set<String> {
        require(itemIds.size <= MAX_CHECK) { "한 번에 ${MAX_CHECK}개까지 확인할 수 있습니다" }
        return bookmarks.bookmarkedAmong(me.memberId, itemIds)
    }

    /** 같은 상품을 여러 번 눌러도 결과가 같다 (PUT) */
    @PutMapping("/{itemId}")
    fun bookmark(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable itemId: String): ChangedResponse =
        ChangedResponse(bookmarks.bookmark(me.memberId, itemId))

    @DeleteMapping("/{itemId}")
    fun unbookmark(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable itemId: String): ChangedResponse =
        ChangedResponse(bookmarks.unbookmark(me.memberId, itemId))

    companion object {
        private const val MAX_CHECK = 200
    }
}

/** 상품을 하트로 담은 사람 수 (로그인 없이): GET /api/v1/products/{itemId}/bookmark-count → { count } */
@RestController
class BookmarkCountController(
    private val bookmarks: BookmarkUseCase,
) {
    @GetMapping("/api/v1/products/{itemId}/bookmark-count")
    fun count(@PathVariable itemId: String): BookmarkCountResponse = BookmarkCountResponse(bookmarks.bookmarkCount(itemId))
}

data class BookmarkCountResponse(val count: Long)

/**
 * 첫 화면 "지금 많이 담는 상품" (로그인 없이)
 *  GET /api/v1/products/trending?limit=10&days=7 → [{ product, addedBy, change, steps }]
 *   addedBy 0 = 인기(리뷰) 순으로 채운 상품, change = up/down/new/same (지난 7일 순위와 비교), steps = 오르내린 계단 수
 */
@RestController
class TrendingController(
    private val trending: TrendingProductsUseCase,
) {
    @GetMapping("/api/v1/products/trending")
    fun trending(
        @RequestParam(defaultValue = "12") limit: Int,
        @RequestParam(defaultValue = "7") days: Long,
    ): List<TrendingProductResponse> =
        trending.trending(TrendingQuery(limit, Duration.ofDays(days)))
            .map { it.toResponse() }
}

data class TrendingProductResponse(val product: ProductSummaryResponse, val addedBy: Int, val change: String, val steps: Int)

private fun TrendingProduct.toResponse(): TrendingProductResponse {
    val (change, steps) = when (val c = change) {
        is RankChange.Moved -> (if (c.steps > 0) "up" else "down") to kotlin.math.abs(c.steps)
        RankChange.New -> "new" to 0
        RankChange.Same -> "same" to 0
    }
    return TrendingProductResponse(product.toSummary(), addedBy, change, steps)
}

data class AddToCartRequest(
    @field:NotBlank @field:Size(max = 32)
    val itemId: String,
    @field:Min(1) @field:Max(99)
    val quantity: Int = 1,
)

data class QuantityRequest(
    @field:Min(1) @field:Max(99)
    val quantity: Int,
)

data class ChangedResponse(val changed: Boolean)

data class CartResponse(
    val lines: List<CartLineResponse>,
    val totalQuantity: Int,
)

data class CartLineResponse(
    val product: ProductSummaryResponse,
    val quantity: Int,
    val addedAt: Instant,
)

fun CartView.toResponse() = CartResponse(
    lines = lines.map { CartLineResponse(it.product.toSummary(), it.quantity, it.addedAt) },
    totalQuantity = totalQuantity,
)
