package com.swacademy.interior.shopping.application.port.`in`

import com.swacademy.interior.recommendation.domain.Product
import java.time.Instant

/** 장바구니: 사고 싶은 상품을 수량과 함께 모은다 (로그인 회원만) */
interface CartUseCase {
    fun cart(memberId: String): CartView

    /** 이미 있는 상품이면 수량을 늘린다. 카탈로그에 없는 상품이면 CartException.ProductNotFound */
    fun add(command: AddToCartCommand): CartView

    /** 장바구니에 없는 상품이면 CartException.ItemNotInCart */
    fun changeQuantity(memberId: String, itemId: String, quantity: Int): CartView

    fun remove(memberId: String, itemId: String): CartView
}

data class AddToCartCommand(
    val memberId: String,
    val itemId: String,
    val quantity: Int = 1,
)

/** 장바구니 화면. 카탈로그에서 사라진 상품은 빠진다 */
class CartView(
    val lines: List<CartEntry>,
) {
    val totalQuantity: Int get() = lines.sumOf { it.quantity }
}

class CartEntry(
    val product: Product,
    val quantity: Int,
    val addedAt: Instant,
)

/** 북마크: 나중에 다시 볼 상품 (로그인 회원만) */
interface BookmarkUseCase {
    /** 최근에 저장한 순. 카탈로그에서 사라진 상품은 빠진다 */
    fun bookmarks(memberId: String): List<Product>

    /** @return 새로 저장했으면 true (이미 있으면 false). 카탈로그에 없는 상품이면 CartException.ProductNotFound */
    fun bookmark(memberId: String, itemId: String): Boolean

    /** @return 실제로 지웠으면 true */
    fun unbookmark(memberId: String, itemId: String): Boolean

    /** 이 상품들 중 북마크한 것 (목록 화면의 하트 표시) */
    fun bookmarkedAmong(memberId: String, itemIds: Collection<String>): Set<String>

    /** 이 상품을 하트로 담은 사람 수 (상세 화면 하트 아래 숫자) */
    fun bookmarkCount(itemId: String): Long
}

/** 회원이 좋아한 상품 (북마크·장바구니, 최근 순). 추천의 취향 반영에 쓴다 */
fun interface LikedProductsUseCase {
    fun recentlyLiked(memberId: String, limit: Int): List<String>
}
