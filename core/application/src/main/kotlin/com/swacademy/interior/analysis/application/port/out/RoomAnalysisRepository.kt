package com.swacademy.interior.analysis.application.port.out

import com.swacademy.interior.analysis.domain.RoomAnalysis
import org.springframework.data.repository.Repository

/**
 * 공간 분석 작업 저장소. Spring Data의 Repository 마커만 확장하고, 필요한 메서드만 선언한다.
 * 영속성 어댑터에서 이 패키지를 JPA 저장소로 등록하므로 구현 클래스가 따로 없다.
 */
interface RoomAnalysisRepository : Repository<RoomAnalysis, String> {
    fun save(analysis: RoomAnalysis): RoomAnalysis
    fun findById(id: String): RoomAnalysis?
    fun delete(analysis: RoomAnalysis)
}
