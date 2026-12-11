package com.swacademy.interior.curation.application.port.out

import com.swacademy.interior.curation.domain.CuratedLook
import org.springframework.data.repository.Repository

/** 큐레이터가 꾸민 방 저장소. Spring Data JPA가 직접 구현한다 */
interface CuratedLookRepository : Repository<CuratedLook, String> {
    fun save(look: CuratedLook): CuratedLook

    fun findById(lookId: String): CuratedLook?

    /** 최근에 꾸민 순 */
    fun findTop30ByOrderByCreatedAtDesc(): List<CuratedLook>
}
