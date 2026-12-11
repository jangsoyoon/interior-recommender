package com.swacademy.interior.guide.application.service

import com.swacademy.interior.guide.application.port.`in`.ServiceGuideUseCase
import com.swacademy.interior.guide.application.port.out.ServiceGuideRepository
import com.swacademy.interior.guide.domain.GuideSection
import org.springframework.stereotype.Service

@Service
class ServiceGuideService(
    private val repository: ServiceGuideRepository,
) : ServiceGuideUseCase {

    /** 안내서는 배포와 함께 바뀌므로 처음 한 번만 읽는다 */
    private val guide by lazy { repository.load() }

    override fun search(query: String, limit: Int): List<GuideSection> {
        require(limit in 1..5) { "limit 은 1~5 사이여야 합니다" }
        return if (query.isBlank()) emptyList() else guide.search(query.take(200), limit)
    }

    override fun forPage(path: String): List<GuideSection> = guide.forPage(path.substringBefore('?').take(200))
}
