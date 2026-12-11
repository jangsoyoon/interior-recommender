package com.swacademy.interior.guide.application.port.out

import com.swacademy.interior.guide.domain.GuideSection
import com.swacademy.interior.guide.domain.ServiceGuide
import org.springframework.data.repository.Repository

/** 서비스 이용 안내서 (어댑터가 안내 문서를 읽어 준다). JPA 저장소가 아니다 */
interface ServiceGuideRepository : Repository<GuideSection, String> {
    fun load(): ServiceGuide
}
