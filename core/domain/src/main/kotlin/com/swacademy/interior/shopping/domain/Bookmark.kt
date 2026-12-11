package com.swacademy.interior.shopping.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * 북마크 (마음에 든 상품). 회원과 상품 한 쌍에 하나 (DB 유일 제약이 동시에 두 번 누른 경우를 막는다).
 * 사고 싶은 상품은 장바구니, 나중에 다시 볼 상품은 북마크
 */
@Entity
@Table(name = "bookmark")
class Bookmark private constructor(
    @Id
    @Column(name = "bookmark_id")
    val id: String,

    @Column(name = "member_id", nullable = false)
    val memberId: String,

    @Column(name = "item_id", nullable = false)
    val itemId: String,

    @Column(name = "saved_at", nullable = false)
    val savedAt: Instant,
) {
    override fun equals(other: Any?): Boolean = other is Bookmark && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        fun of(memberId: String, itemId: String, at: Instant = Instant.now()): Bookmark {
            require(memberId.isNotBlank()) { "회원 번호가 비어 있습니다" }
            require(itemId.isNotBlank()) { "상품 번호가 비어 있습니다" }
            return Bookmark(UUID.randomUUID().toString(), memberId, itemId, at)
        }
    }
}
