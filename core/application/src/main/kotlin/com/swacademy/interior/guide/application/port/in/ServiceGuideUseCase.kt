package com.swacademy.interior.guide.application.port.`in`

import com.swacademy.interior.guide.domain.GuideSection

/** 서비스 사용법 안내 (도우미가 "이 화면 어떻게 써요?", "배송은 어떻게 돼요?"에 근거로 쓴다) */
interface ServiceGuideUseCase {
    /** 질문과 맞는 안내 꼭지 (맞는 순) */
    fun search(query: String, limit: Int = 3): List<GuideSection>

    /** 지금 화면 주소를 설명하는 꼭지 */
    fun forPage(path: String): List<GuideSection>
}
