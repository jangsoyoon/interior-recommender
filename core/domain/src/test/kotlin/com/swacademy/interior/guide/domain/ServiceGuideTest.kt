package com.swacademy.interior.guide.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ServiceGuideTest {

    private val guide = ServiceGuide.parse(
        """
        # 룸메이트 안내

        ## 사진으로 시작하기는 어떻게 써요?
        pages: /start
        지금 공간 사진을 올리고, 원하는 스타일 사진을 올리거나 건너뛰고, 공간과 쓰는 사람을 고르면 어울리는 가구를 골라 드려요.

        ## 주문하면 배송은 어떻게 돼요?
        pages: /cart, /me
        시연용 주문이라 결제 없이 주문되고, 상품 준비 중 → 배송 중 → 배송 완료로 바뀌어요.

        ## 분석 결과 화면 보는 법
        pages: /rooms/*
        사진 속 가구와 어울리는 세트를 보여 줘요.
        """.trimIndent(),
    )

    @Test
    fun `제목으로 꼭지를 나누고 화면 주소를 잇는다`() {
        assertThat(guide.sections.map { it.title }).containsExactly("사진으로 시작하기는 어떻게 써요?", "주문하면 배송은 어떻게 돼요?", "분석 결과 화면 보는 법")
        assertThat(guide.sections.first().body).doesNotContain("pages:")
        assertThat(guide.forPage("/start").map { it.id }).containsExactly("g1")
        assertThat(guide.forPage("/rooms/abc").map { it.id }).containsExactly("g3")
        assertThat(guide.forPage("/products/X")).isEmpty()
    }

    @Test
    fun `조사가 붙어도 질문과 맞는 꼭지를 찾고, 상관없는 질문은 비운다`() {
        assertThat(guide.search("배송은 언제 와요?").first().title).isEqualTo("주문하면 배송은 어떻게 돼요?")
        assertThat(guide.search("사진을 올리는 방법").first().id).isEqualTo("g1")
        assertThat(guide.search("오늘 날씨")).isEmpty()
    }
}
