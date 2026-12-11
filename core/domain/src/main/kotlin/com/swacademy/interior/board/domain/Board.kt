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
 * 상태는 도메인 메서드로만 바뀐다: create → pin/unpin, addPhoto/removePhoto(추구미만), rename, publish/hide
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

    /** 추구미 사진. 사진 파일과 분석 결과는 공간 분석(analysisId)이 가지고, 보드는 어떤 사진을 모았는지만 안다 */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "board_photo", joinColumns = [JoinColumn(name = "board_id")])
    @OrderColumn(name = "photo_order")
    protected var photos: MutableList<BoardPhoto> = mutableListOf()

    /** 담은 순서대로 */
    fun pins(): List<BoardPin> = pins.toList()

    /** 올린 순서대로 */
    fun photos(): List<BoardPhoto> = photos.toList()

    fun hasPhoto(analysisId: String): Boolean = photos.any { it.analysisId == analysisId }

    /**
     * 사진을 더 올릴 수 있는지 확인한다. 사진 파일을 저장하기 전에 불러서,
     * 어차피 못 붙일 사진이 저장소에 남지 않게 한다.
     */
    fun checkPhotoSlot() {
        require(photos.size < MAX_PHOTOS) { "보드 하나에는 사진을 ${MAX_PHOTOS}장까지 올릴 수 있습니다" }
    }

    /**
     * 추구미 사진을 붙인다. 같은 분석은 한 번만.
     * @param credit 외부 사진(Unsplash 등)이면 원본 주소·작가. 화면은 서버 파일 대신 원본 주소로 보여 주고 작가를 밝힌다
     */
    fun addPhoto(analysisId: String, at: Instant = Instant.now(), credit: PhotoCredit? = null): Boolean {
        require(analysisId.isNotBlank()) { "분석 번호가 비어 있습니다" }
        checkPhotoSlot()
        if (hasPhoto(analysisId)) return false
        photos += BoardPhoto(analysisId, at, credit?.sourceUrl, credit?.authorName, credit?.authorUrl, credit?.pageUrl)
        return true
    }

    /** @return 실제로 뺐으면 true */
    fun removePhoto(analysisId: String): Boolean = photos.removeIf { it.analysisId == analysisId }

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
        const val MAX_PHOTOS = 100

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

/** 추구미 보드에 올린 사진 하나 (사진 파일·분석은 공간 분석이 가진다). 외부 사진이면 원본 주소와 작가를 함께 */
@Embeddable
class BoardPhoto(
    @Column(name = "analysis_id", nullable = false)
    val analysisId: String,

    @Column(name = "added_at", nullable = false)
    val addedAt: Instant,

    @Column(name = "source_url")
    val sourceUrl: String? = null,

    @Column(name = "author_name")
    val authorName: String? = null,

    @Column(name = "author_url")
    val authorUrl: String? = null,

    @Column(name = "page_url")
    val pageUrl: String? = null,
) {
    fun credit(): PhotoCredit? =
        if (sourceUrl != null && authorName != null && authorUrl != null && pageUrl != null) PhotoCredit(sourceUrl, authorName, authorUrl, pageUrl) else null

    override fun equals(other: Any?): Boolean = other is BoardPhoto && other.analysisId == analysisId
    override fun hashCode(): Int = analysisId.hashCode()
}

/**
 * 외부 사진의 출처 (Unsplash 가이드라인: 원본 주소로 보여 주고 작가·Unsplash 를 밝힌다).
 * @param sourceUrl 화면에 쓰는 원본 이미지 주소 @param pageUrl 사진 페이지 (Unsplash 링크)
 */
data class PhotoCredit(val sourceUrl: String, val authorName: String, val authorUrl: String, val pageUrl: String) {
    init {
        listOf(sourceUrl, authorUrl, pageUrl).forEach { require(it.startsWith("https://")) { "출처 주소는 https 여야 합니다" } }
        require(authorName.isNotBlank() && authorName.length <= 100) { "작가 이름은 1~100자여야 합니다" }
    }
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

    /** 사진은 추구미 보드에만 올릴 수 있다 */
    class PhotoNotAllowed(val boardId: String) : BoardException("사진은 추구미 보드에만 올릴 수 있습니다")

    /** 이 보드에 없는 사진 (다른 보드의 사진 번호로 파일을 꺼내 보지 못하게) */
    class PhotoNotFound(val analysisId: String) : BoardException("사진을 찾을 수 없습니다")

    /** 사진 분석이 아직 안 끝났거나 실패해서 사진 속 가구를 모른다 */
    class PhotoNotAnalyzed(val analysisId: String) : BoardException("사진 분석이 아직 끝나지 않았습니다")

    class PieceNotFound(val analysisId: String, val index: Int) : BoardException("사진 속 가구를 찾을 수 없습니다")
}
