package com.swacademy.interior.shopping.application.port.out

import com.swacademy.interior.shopping.domain.Bookmark
import org.springframework.data.repository.Repository

/** 북마크 저장소. Spring Data JPA가 직접 구현한다 (메서드 이름으로 쿼리) */
interface BookmarkRepository : Repository<Bookmark, String> {
    fun save(bookmark: Bookmark): Bookmark

    fun findByMemberIdAndItemId(memberId: String, itemId: String): Bookmark?

    /** 최근에 저장한 순 */
    fun findByMemberIdOrderBySavedAtDesc(memberId: String): List<Bookmark>

    fun findByMemberIdAndItemIdIn(memberId: String, itemIds: Collection<String>): List<Bookmark>

    fun delete(bookmark: Bookmark)

    /** 이 상품을 담은(북마크한) 사람 수 */
    fun countByItemId(itemId: String): Long
}
