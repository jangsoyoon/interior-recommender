package com.swacademy.interior.shopping.application.service

import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.BookmarkUseCase
import com.swacademy.interior.shopping.application.port.`in`.LikedProductsUseCase
import com.swacademy.interior.shopping.application.port.out.BookmarkRepository
import com.swacademy.interior.shopping.application.port.out.CartRepository
import com.swacademy.interior.shopping.domain.Bookmark
import com.swacademy.interior.shopping.domain.CartException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class BookmarkService(
    private val bookmarks: BookmarkRepository,
    private val carts: CartRepository,
    private val products: ProductRepository,
) : BookmarkUseCase, LikedProductsUseCase {

    @Transactional(readOnly = true)
    override fun bookmarks(memberId: String): List<Product> {
        val ids = bookmarks.findByMemberIdOrderBySavedAtDesc(memberId).map { it.itemId }
        val byId = products.findAllByIds(ids.map(::ProductId)).associateBy { it.id.value }
        return ids.mapNotNull { byId[it] }
    }

    override fun bookmark(memberId: String, itemId: String): Boolean {
        if (bookmarks.findByMemberIdAndItemId(memberId, itemId) != null) return false
        products.findById(ProductId(itemId)) ?: throw CartException.ProductNotFound(itemId)
        bookmarks.save(Bookmark.of(memberId, itemId))
        return true
    }

    override fun unbookmark(memberId: String, itemId: String): Boolean {
        val found = bookmarks.findByMemberIdAndItemId(memberId, itemId) ?: return false
        bookmarks.delete(found)
        return true
    }

    @Transactional(readOnly = true)
    override fun bookmarkedAmong(memberId: String, itemIds: Collection<String>): Set<String> {
        if (itemIds.isEmpty()) return emptySet()
        return bookmarks.findByMemberIdAndItemIdIn(memberId, itemIds).map { it.itemId }.toSet()
    }

    @Transactional(readOnly = true)
    override fun bookmarkCount(itemId: String): Long = bookmarks.countByItemId(itemId)

    /** 북마크와 장바구니를 저장한 시각 순으로 섞어 (같은 상품은 한 번만) */
    @Transactional(readOnly = true)
    override fun recentlyLiked(memberId: String, limit: Int): List<String> {
        val saved = bookmarks.findByMemberIdOrderBySavedAtDesc(memberId).map { it.itemId to it.savedAt }
        val inCart = carts.findById(memberId)?.lines().orEmpty().map { it.itemId to it.addedAt }
        return (saved + inCart).sortedByDescending { it.second }.map { it.first }.distinct().take(limit)
    }
}
