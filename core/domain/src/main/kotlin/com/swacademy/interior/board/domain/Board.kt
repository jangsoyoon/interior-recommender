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

/**
 * 보드에 올린 사진이 무엇인지: 실제 집 사진(MY_HOME, 올린 사람이 사는 공간) / 따라 하고 싶은 스타일 사진(STYLE).
 * 보드에 올리는 사진은 대부분 자기 집을 찍은 것이라, 올릴 때 고르게 하고 집 구경에서 "실제 집"으로 보여 준다.
 * 실제 집 사진은 올린 사람이 "내 공간"에도 저장할 수 있다
 */
enum class BoardPhotoKind(val label: String) {
    MY_HOME("실제 집"),
    STYLE("스타일");

    companion object {
        /** "my_home", "MY_HOME" 등. 비었거나 모르는 값이면 STYLE (예전 사진도 STYLE) */
        fun of(value: String?): BoardPhotoKind = entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: STYLE
    }
}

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
    fun addPhoto(
        analysisId: String,
        at: Instant = Instant.now(),
        credit: PhotoCredit? = null,
        kind: BoardPhotoKind = BoardPhotoKind.STYLE,
        shared: Boolean = false,
    ): Boolean {
        require(analysisId.isNotBlank()) { "분석 번호가 비어 있습니다" }
        checkPhotoSlot()
        if (hasPhoto(analysisId)) return false
        // 외부 사진(Unsplash 등)은 올린 사람의 집이 아니다
        val photoKind = if (credit != null) BoardPhotoKind.STYLE else kind
        photos += BoardPhoto(analysisId, at, credit?.sourceUrl, credit?.authorName, credit?.authorUrl, credit?.pageUrl, kind = photoKind).also {
            if (shared) it.share(true, at)
        }
        return true
    }

    /**
     * 집 구경에 올리거나 내린다 (공개 단위는 보드가 아니라 사진 한 장). 직접 올린 사진만 (저장해 온 남의 사진은 안 된다).
     * @return 바뀌었으면 true
     */
    fun sharePhoto(analysisId: String, shared: Boolean, at: Instant = Instant.now()): Boolean {
        val photo = photoOf(analysisId) ?: return false
        require(!photo.isSaved()) { "저장해 온 사진은 집 구경에 올릴 수 없습니다" }
        if (photo.shared == shared) return false
        photo.share(shared, at)
        return true
    }

    /** 집 구경에 올린 사진 (직접 올린 것만) */
    fun sharedPhotos(): List<BoardPhoto> = photos.filter { !it.isSaved() && it.shared }

    /**
     * 이 보드의 사진을 볼 수 있는지: 주인은 늘, 남은 집 구경에 올린 사진만.
     * (예전 공개 보드 규칙도 남겨 둔다: 공개 보드면 그 보드 사진을 볼 수 있다)
     */
    fun canSeePhoto(analysisId: String, viewerId: String?): Boolean {
        val photo = photoOf(analysisId) ?: return false
        return isVisibleTo(viewerId) || (!photo.isSaved() && photo.shared)
    }

    /**
     * 직접 올린 사진이 실제 집 사진인지 스타일 사진인지 고친다. 저장해 온 사진·외부 사진은 바꿀 수 없다.
     * @return 바뀌었으면 true
     */
    fun markPhoto(analysisId: String, kind: BoardPhotoKind): Boolean {
        val photo = photoOf(analysisId) ?: return false
        require(!photo.isSaved()) { "저장해 온 사진은 바꿀 수 없습니다" }
        require(kind == BoardPhotoKind.STYLE || photo.credit() == null) { "외부 사진은 실제 집 사진으로 바꿀 수 없습니다" }
        if (photo.kind == kind) return false
        photo.markAs(kind)
        return true
    }

    /**
     * 남의 공개 보드 사진을 내 보드에 저장한다 (핀터레스트의 "저장"). 사진 파일·분석은 원래 것을 함께 쓰고, 어디서 왔는지 남긴다.
     * 추구미 보드에만, 같은 사진은 한 번만
     */
    fun savePhoto(from: Board, analysisId: String, at: Instant = Instant.now()): Boolean {
        require(kind == BoardKind.INSPIRATION) { "사진은 추구미 보드에만 저장할 수 있습니다" }
        val origin = from.photos.firstOrNull { it.analysisId == analysisId } ?: throw IllegalArgumentException("그 보드에 없는 사진입니다")
        require(from.id != id) { "같은 보드에는 저장할 수 없습니다" }
        checkPhotoSlot()
        if (hasPhoto(analysisId)) return false
        // 저장해 온 사진도 원래 무엇이었는지(누군가의 실제 집인지) 그대로 둔다
        photos += BoardPhoto(analysisId, at, origin.sourceUrl, origin.authorName, origin.authorUrl, origin.pageUrl, origin.originBoardId(from.id), origin.kind)
        return true
    }

    /** 이 보드에서 처음 올린 사진만 (다른 보드에서 저장해 온 것 빼고) */
    fun ownPhotos(): List<BoardPhoto> = photos.filter { !it.isSaved() }

    fun photoOf(analysisId: String): BoardPhoto? = photos.firstOrNull { it.analysisId == analysisId }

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

    /** 다른 보드에서 저장해 온 사진이면 처음 올린 보드 (저장한 사진을 빼도 원래 사진·분석은 지우지 않는다) */
    @Column(name = "saved_from_board_id")
    val savedFromBoardId: String? = null,

    kind: BoardPhotoKind = BoardPhotoKind.STYLE,
) {
    /** 실제 집 사진인지 스타일 사진인지 (Board.markPhoto 로만 바뀐다) */
    @Enumerated(EnumType.STRING)
    @Column(name = "photo_kind", nullable = false)
    var kind: BoardPhotoKind = kind
        protected set

    internal fun markAs(kind: BoardPhotoKind) {
        this.kind = kind
    }

    /** 집 구경에 올렸는지 (Board.sharePhoto 로만 바뀐다). 올린 시각은 피드 최근순에 쓴다 */
    @Column(name = "shared", nullable = false)
    var shared: Boolean = false
        protected set

    @Column(name = "shared_at")
    var sharedAt: Instant? = null
        protected set

    internal fun share(on: Boolean, at: Instant) {
        shared = on
        sharedAt = if (on) at else null
    }

    fun isSaved(): Boolean = savedFromBoardId != null

    /** 저장의 저장도 처음 올린 보드를 가리키게 */
    fun originBoardId(currentBoardId: String): String = savedFromBoardId ?: currentBoardId

    fun credit(): PhotoCredit? {
        val source = sourceUrl ?: return null
        val name = authorName ?: return null
        val author = authorUrl ?: return null
        val page = pageUrl ?: return null
        return PhotoCredit(source, name, author, page)
    }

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

    class MemberNotFound(val memberId: String) : BoardException("회원을 찾을 수 없습니다")

    /** 사진 분석이 아직 안 끝났거나 실패해서 사진 속 가구를 모른다 */
    class PhotoNotAnalyzed(val analysisId: String) : BoardException("사진 분석이 아직 끝나지 않았습니다")

    class PieceNotFound(val analysisId: String, val index: Int) : BoardException("사진 속 가구를 찾을 수 없습니다")
}
