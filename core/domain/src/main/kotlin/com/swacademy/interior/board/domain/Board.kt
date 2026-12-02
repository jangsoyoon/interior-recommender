package com.swacademy.interior.board.domain

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OrderColumn
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/** 보드 종류: 우리 집(공간마다 저장한 짝꿍) / 추구미(따라 하고 싶은 집 사진) */
enum class BoardKind { HOME, INSPIRATION }

/** 공개 여부. 내 방 사진·취향은 사적인 정보라 기본은 비공개, 사용자가 직접 켠다 */
enum class Visibility { PRIVATE, PUBLIC }

/**
 * 보드. 회원이 저장한 상품(핀)을 모은다. 도메인 엔티티와 JPA 엔티티를 통합한다.
 * 상태는 도메인 메서드로만 바뀐다: create → pin/unpin, rename, publish/hide
 */
@Entity
@Table(name = "board")
class Board private constructor(
    @Id
    @Column(name = "board_id")
    val id: String,

    @Column(name = "owner_id", nullable = false)
    val ownerId: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    val kind: BoardKind,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,

    title: String,
) {
    @Column(name = "title", nullable = false)
    var title: String = BoardTitle.validated(title)
        protected set

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false)
    var visibility: Visibility = Visibility.PRIVATE
        protected set

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "board_pin", joinColumns = [JoinColumn(name = "board_id")])
    @OrderColumn(name = "pin_order")
    protected var pins: MutableList<BoardPin> = mutableListOf()

    /** 담은 순서대로 */
    fun pins(): List<BoardPin> = pins.toList()

    fun isOwnedBy(memberId: String?): Boolean = memberId != null && ownerId == memberId

    /** 비공개 보드는 주인만 볼 수 있다 */
    fun isVisibleTo(memberId: String?): Boolean = visibility == Visibility.PUBLIC || isOwnedBy(memberId)

    /**
     * 상품을 담는다. 이미 담긴 상품이면 아무것도 바꾸지 않는다.
     * @return 새로 담았으면 true
     */
    fun pin(itemId: String, analysisId: String? = null, at: Instant = Instant.now()): Boolean {
        require(itemId.isNotBlank()) { "상품 번호가 비어 있습니다" }
        if (pins.any { it.itemId == itemId }) return false
        require(pins.size < MAX_PINS) { "보드 하나에는 ${MAX_PINS}개까지 담을 수 있습니다" }
        pins += BoardPin(itemId, analysisId, at)
        return true
    }

    /** @return 실제로 뺐으면 true */
    fun unpin(itemId: String): Boolean = pins.removeIf { it.itemId == itemId }

    fun rename(newTitle: String) {
        title = BoardTitle.validated(newTitle)
    }

    fun publish() {
        visibility = Visibility.PUBLIC
    }

    fun hide() {
        visibility = Visibility.PRIVATE
    }

    override fun equals(other: Any?): Boolean = other is Board && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val MAX_PINS = 200

        fun create(ownerId: String, kind: BoardKind, title: String, at: Instant = Instant.now()): Board {
            require(ownerId.isNotBlank()) { "보드 주인이 없습니다" }
            return Board(UUID.randomUUID().toString(), ownerId, kind, at, title)
        }
    }
}

/** 보드에 담은 상품 하나 */
@Embeddable
class BoardPin(
    @Column(name = "item_id", nullable = false)
    val itemId: String,

    /** 어떤 공간 분석을 보고 담았는지 (공간 사진 옆에 모아 보여 줄 때) */
    @Column(name = "analysis_id")
    val analysisId: String?,

    @Column(name = "pinned_at", nullable = false)
    val pinnedAt: Instant,
) {
    override fun equals(other: Any?): Boolean = other is BoardPin && other.itemId == itemId
    override fun hashCode(): Int = itemId.hashCode()
}

/** 보드 제목: 앞뒤 공백 없이 1~40자 */
object BoardTitle {
    private const val MAX = 40

    fun validated(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= MAX) { "보드 제목은 1~${MAX}자여야 합니다" }
        return trimmed
    }
}

sealed class BoardException(message: String) : RuntimeException(message) {
    /** 없거나, 비공개라서 볼 수 없는 보드 (있다는 사실도 알리지 않는다) */
    class NotFound(val boardId: String) : BoardException("보드를 찾을 수 없습니다")

    /** 볼 수는 있지만 바꿀 권한이 없는 보드 (남의 공개 보드) */
    class NotOwner(val boardId: String) : BoardException("내 보드만 바꿀 수 있습니다")

    class ProductNotFound(val itemId: String) : BoardException("상품을 찾을 수 없습니다")
}
