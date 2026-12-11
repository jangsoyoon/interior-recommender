package com.swacademy.interior.shopping.adapter.`in`.web

import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.adapter.`in`.web.ProductSummaryResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.toSummary
import com.swacademy.interior.shopping.application.port.`in`.AddToCartCommand
import com.swacademy.interior.shopping.application.port.`in`.BookmarkUseCase
import com.swacademy.interior.shopping.application.port.`in`.CartUseCase
import com.swacademy.interior.shopping.application.port.`in`.CartView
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
