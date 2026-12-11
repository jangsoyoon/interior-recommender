package com.swacademy.interior.analysis.application.port.out

import com.swacademy.interior.analysis.domain.MySpace
import org.springframework.data.repository.Repository

/** 내 공간 저장소. Spring Data JPA가 직접 구현한다 (메서드 이름으로 쿼리) */
interface MySpaceRepository : Repository<MySpace, String> {
    fun save(space: MySpace): MySpace

    fun findById(id: String): MySpace?

    fun findByMemberIdAndAnalysisId(memberId: String, analysisId: String): MySpace?

    /** 최근에 저장한 순 */
    fun findByMemberIdOrderBySavedAtDesc(memberId: String): List<MySpace>

    /** 누군가의 내 공간인 분석은 보드에서 빼도 지우지 않는다 */
    fun existsByAnalysisId(analysisId: String): Boolean

    fun delete(space: MySpace)
}
