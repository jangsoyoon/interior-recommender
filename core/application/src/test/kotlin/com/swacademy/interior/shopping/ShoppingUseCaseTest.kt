package com.swacademy.interior.shopping

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.shopping.application.port.`in`.AddToCartCommand
import com.swacademy.interior.shopping.application.port.`in`.BookmarkUseCase
import com.swacademy.interior.shopping.application.port.`in`.CartUseCase
import com.swacademy.interior.shopping.application.port.`in`.LikedProductsUseCase
import com.swacademy.interior.shopping.application.port.out.BookmarkRepository
import com.swacademy.interior.shopping.application.port.out.CartRepository
import com.swacademy.interior.shopping.application.service.BookmarkService
import com.swacademy.interior.shopping.application.service.CartService
import com.swacademy.interior.shopping.domain.Bookmark
import com.swacademy.interior.shopping.domain.Cart
import com.swacademy.interior.shopping.domain.CartException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 장바구니·북마크. UseCase 인터페이스 기준으로만 테스트한다. */
class ShoppingUseCaseTest {

    private val products = FakeProductRepository().apply {
        save(product("T1", TABLES), product("C1", CHAIRS), product("C2", CHAIRS))
    }
    private val carts = InMemoryCarts()
    private val saved = InMemoryBookmarks()

    private val cart: CartUseCase = CartService(carts, products)
    private val bookmarkService = BookmarkService(saved, carts, products)
    private val bookmarks: BookmarkUseCase = bookmarkService
    private val liked: LikedProductsUseCase = bookmarkService

    private val me = "member-me"

    @Test
    fun `장바구니에 담으면 상품 정보와 수량이 보이고, 다시 담으면 수량이 는다`() {
        cart.add(AddToCartCommand(me, "T1"))
        val view = cart.add(AddToCartCommand(me, "T1", quantity = 2))

        assertThat(view.lines.single().product.id.value).isEqualTo("T1")
        assertThat(view.lines.single().quantity).isEqualTo(3)
        assertThat(view.totalQuantity).isEqualTo(3)
    }

    @Test
    fun `없는 상품은 담지 못한다`() {
        assertThatThrownBy { cart.add(AddToCartCommand(me, "NOPE")) }.isInstanceOf(CartException.ProductNotFound::class.java)
        assertThat(cart.cart(me).lines).isEmpty()
    }

    @Test
    fun `수량을 바꾸고 뺄 수 있다`() {
        cart.add(AddToCartCommand(me, "T1"))
        cart.add(AddToCartCommand(me, "C1"))

        assertThat(cart.changeQuantity(me, "C1", 4).lines.map { it.quantity }).containsExactly(1, 4)
        assertThat(cart.remove(me, "T1").lines.map { it.product.id.value }).containsExactly("C1")
        assertThatThrownBy { cart.changeQuantity("someone-else", "C1", 2) }.isInstanceOf(CartException.ItemNotInCart::class.java)
    }

    @Test
    fun `카탈로그에서 사라진 상품은 장바구니 화면에서 빠진다`() {
        cart.add(AddToCartCommand(me, "T1"))
        products.delete("T1")

        assertThat(cart.cart(me).lines).isEmpty()
    }

    @Test
    fun `북마크는 한 번만 저장되고 최근 순으로 보이며 지울 수 있다`() {
        assertThat(bookmarks.bookmark(me, "C1")).isTrue()
        assertThat(bookmarks.bookmark(me, "C1")).isFalse()
        bookmarks.bookmark(me, "T1")

        assertThat(bookmarks.bookmarks(me).map { it.id.value }).containsExactly("T1", "C1")
        assertThat(bookmarks.bookmarkedAmong(me, listOf("T1", "C2"))).containsExactly("T1")
        assertThat(bookmarks.unbookmark(me, "T1")).isTrue()
        assertThat(bookmarks.unbookmark(me, "T1")).isFalse()
        assertThat(bookmarks.bookmarks("someone-else")).isEmpty()
        bookmarks.bookmark("someone-else", "C1")
        assertThat(bookmarks.bookmarkCount("C1")).isEqualTo(2) // 나 + 다른 사람
        assertThat(bookmarks.bookmarkCount("T1")).isZero()
    }

    @Test
    fun `좋아한 상품은 북마크와 장바구니를 최근 순으로 합친다`() {
        bookmarks.bookmark(me, "C1")
        cart.add(AddToCartCommand(me, "T1"))
        bookmarks.bookmark(me, "T1")

        assertThat(liked.recentlyLiked(me, 10)).containsExactly("T1", "C1")
        assertThat(liked.recentlyLiked(me, 1)).hasSize(1)
    }
}

private class InMemoryCarts : CartRepository {
    private val store = mutableMapOf<String, Cart>()
    override fun save(cart: Cart): Cart = cart.also { store[it.memberId] = it }
    override fun findById(memberId: String): Cart? = store[memberId]
}

private class InMemoryBookmarks : BookmarkRepository {
    private val store = mutableListOf<Bookmark>()
    override fun save(bookmark: Bookmark): Bookmark = bookmark.also { store += it }
    override fun findByMemberIdAndItemId(memberId: String, itemId: String): Bookmark? =
        store.firstOrNull { it.memberId == memberId && it.itemId == itemId }
    // 같은 시각에 저장한 경우에도 나중에 넣은 것이 먼저
    override fun findByMemberIdOrderBySavedAtDesc(memberId: String): List<Bookmark> =
        store.filter { it.memberId == memberId }.reversed().sortedByDescending { it.savedAt }
    override fun findByMemberIdAndItemIdIn(memberId: String, itemIds: Collection<String>): List<Bookmark> =
        store.filter { it.memberId == memberId && it.itemId in itemIds }
    override fun delete(bookmark: Bookmark) {
        store.remove(bookmark)
    }
    override fun countByItemId(itemId: String): Long = store.count { it.itemId == itemId }.toLong()
}
