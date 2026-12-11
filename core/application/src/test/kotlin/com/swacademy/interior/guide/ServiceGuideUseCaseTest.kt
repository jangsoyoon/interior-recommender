package com.swacademy.interior.guide

import com.swacademy.interior.guide.application.port.`in`.ServiceGuideUseCase
import com.swacademy.interior.guide.application.port.out.ServiceGuideRepository
import com.swacademy.interior.guide.application.service.ServiceGuideService
import com.swacademy.interior.guide.domain.ServiceGuide
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 서비스 안내. UseCase 인터페이스 기준으로만 테스트한다 */
class ServiceGuideUseCaseTest {

    private var loads = 0
    private val guide: ServiceGuideUseCase = ServiceGuideService(object : ServiceGuideRepository {
        override fun load(): ServiceGuide {
            loads++
            return ServiceGuide.parse(
                "## 보드는 뭐예요?\npages: /boards, /boards/*\n마음에 드는 인테리어 사진을 모아 두는 곳이에요.\n\n## 하트는 뭐예요?\n상품을 찜해 두는 버튼이에요.",
            )
        }
    })

    @Test
    fun `질문과 화면으로 안내를 찾고, 안내서는 한 번만 읽는다`() {
        assertThat(guide.search("보드가 뭐예요").map { it.title }).containsExactly("보드는 뭐예요?")
        assertThat(guide.forPage("/boards/123?x=1").map { it.title }).containsExactly("보드는 뭐예요?")
        assertThat(guide.search("  ")).isEmpty()
        assertThat(loads).isEqualTo(1)
    }

    @Test
    fun `한 번에 다섯 개까지만`() {
        assertThatThrownBy { guide.search("보드", 9) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
