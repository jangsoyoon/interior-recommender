package com.swacademy.interior.curation.domain

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OrderColumn
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * 집구경 큐레이터가 꾸민 방 하나: 주제(예: 원목 내추럴 침실) · 제목 · 이야기 · 고른 상품과 한 줄 설명.
 * 실제 사람의 집이 아니라 큐레이터(에이전트)가 카탈로그로 꾸민 방이라는 것을 화면에 밝힌다
 */
@Entity
@Table(name = "curated_look")
class CuratedLook private constructor(
    @Id
    @Column(name = "look_id")
    val id: String,

    @Column(name = "theme", nullable = false)
    val theme: String,

    @Column(name = "title", nullable = false)
    val title: String,

    @Column(name = "story", nullable = false)
    val story: String,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,
) {
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "curated_look_item", joinColumns = [JoinColumn(name = "look_id")])
    @OrderColumn(name = "line_order")
    protected var items: MutableList<CuratedItem> = mutableListOf()

    fun items(): List<CuratedItem> = items.toList()

    override fun equals(other: Any?): Boolean = other is CuratedLook && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val MIN_ITEMS = 3
        const val MAX_ITEMS = 8
        const val THEME_MAX = 60
        const val TITLE_MAX = 40
        const val STORY_MAX = 600

        fun publish(theme: String, title: String, story: String, items: List<CuratedItem>, at: Instant = Instant.now()): CuratedLook {
            val t = theme.trim()
            val name = title.trim()
            val body = story.trim()
            require(t.isNotEmpty() && t.length <= THEME_MAX) { "주제는 1~${THEME_MAX}자여야 합니다" }
            require(name.isNotEmpty() && name.length <= TITLE_MAX) { "제목은 1~${TITLE_MAX}자여야 합니다" }
            require(body.isNotEmpty() && body.length <= STORY_MAX) { "이야기는 1~${STORY_MAX}자여야 합니다" }
            val unique = items.distinctBy { it.itemId }
            require(unique.size in MIN_ITEMS..MAX_ITEMS) { "상품은 ${MIN_ITEMS}~${MAX_ITEMS}개여야 합니다" }
            return CuratedLook(UUID.randomUUID().toString(), t, name, body, at).apply { this.items += unique }
        }
    }
}

/** 꾸민 방의 상품 하나와 큐레이터의 한 줄 설명 */
@Embeddable
class CuratedItem(
    @Column(name = "item_id", nullable = false)
    val itemId: String,

    note: String,
) {
    @Column(name = "note", nullable = false)
    val note: String = note.trim().take(NOTE_MAX)

    init {
        require(itemId.isNotBlank()) { "상품 번호가 비어 있습니다" }
    }

    companion object {
        const val NOTE_MAX = 80
    }
}
