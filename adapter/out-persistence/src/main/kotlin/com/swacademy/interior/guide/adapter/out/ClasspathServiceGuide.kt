package com.swacademy.interior.guide.adapter.out

import com.swacademy.interior.guide.application.port.out.ServiceGuideRepository
import com.swacademy.interior.guide.domain.ServiceGuide
import org.slf4j.LoggerFactory
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Component

/** 안내서는 코드와 함께 배포하는 문서 (resources/guide/service-guide.md). 고치면 다시 띄우면 된다 */
@Component
class ClasspathServiceGuide : ServiceGuideRepository {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun load(): ServiceGuide {
        val resource = ClassPathResource(PATH)
        if (!resource.exists()) {
            log.warn("서비스 안내서가 없어요: {}", PATH)
            return ServiceGuide(emptyList())
        }
        val guide = ServiceGuide.parse(resource.inputStream.use { String(it.readAllBytes(), Charsets.UTF_8) })
        log.info("서비스 안내서 {}꼭지", guide.sections.size)
        return guide
    }

    companion object {
        const val PATH = "guide/service-guide.md"
    }
}
