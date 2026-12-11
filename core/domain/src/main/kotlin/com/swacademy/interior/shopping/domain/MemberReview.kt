package com.swacademy.interior.shopping.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * 우리 서비스 회원이 쓴 상품 리뷰. 산 상품에만 쓸 수 있다 (자격은 서비스가 구매 기록으로 확인한다).
 * 회원과 상품 한 쌍에 하나: 다시 쓰면 고친다 (edit)
 */
@Entity
@Table(name = "member_review")
class MemberReview private constructor(
    @Id
    @Column(name = "review_id")
    val id: String,

    @Column(name = "member_id", nullable = false)
    val memberId: String,

    @Column(name = "item_id", nullable = false)
    val itemId: String,

    rating: Int,
    title: String,
    body: String,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,
) {
    @Column(name = "rating", nullable = false)
    var rating: Int = rating
        protected set

    @Column(name = "title", nullable = false)
    var title: String = title
        protected set

    @Column(name = "body", nullable = false)
    var body: String = body
        protected set

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = createdAt
        protected set

    fun edit(rating: Int, title: String, body: String, at: Instant = Instant.now()) {
        val content = ReviewContent.validated(rating, title, body)
        this.rating = content.rating
        this.title = content.title
        this.body = content.body
        updatedAt = at
    }

    override fun equals(other: Any?): Boolean = other is MemberReview && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        fun write(memberId: String, itemId: String, rating: Int, title: String, body: String, at: Instant = Instant.now()): MemberReview {
            require(memberId.isNotBlank() && itemId.isNotBlank()) { "회원·상품 번호가 비어 있습니다" }
            val c = ReviewContent.validated(rating, title, body)
            return MemberReview(UUID.randomUUID().toString(), memberId, itemId, c.rating, c.title, c.body, at)
        }
    }
}

/** 리뷰 내용 규칙: 별점 1~5, 제목 1~60자, 본문 10~2,000자 (앞뒤 공백은 지운다) */
data class ReviewContent(val rating: Int, val title: String, val body: String) {
    companion object {
        const val TITLE_MAX = 60
        const val BODY_MIN = 10
        const val BODY_MAX = 2_000

        fun validated(rating: Int, title: String, body: String): ReviewContent {
            val t = title.trim()
            val b = body.trim()
            require(rating in 1..5) { "별점은 1~5점이어야 합니다" }
            require(t.isNotEmpty() && t.length <= TITLE_MAX) { "제목은 1~${TITLE_MAX}자여야 합니다" }
            require(b.length in BODY_MIN..BODY_MAX) { "내용은 ${BODY_MIN}~${BODY_MAX}자여야 합니다" }
            return ReviewContent(rating, t, b)
        }
    }
}

sealed class ReviewException(message: String) : RuntimeException(message) {
    class NotPurchased(itemId: String) : ReviewException("구매한 상품만 리뷰를 쓸 수 있어요: $itemId")
    class ReviewNotFound(itemId: String) : ReviewException("쓴 리뷰가 없습니다: $itemId")
}
