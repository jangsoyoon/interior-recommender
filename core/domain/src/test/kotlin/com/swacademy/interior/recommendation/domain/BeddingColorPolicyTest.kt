package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class BeddingColorPolicyTest {

    private fun suggest(colors: Set<String>, styles: Set<String> = emptySet()) =
        BeddingColorPolicy.suggest(RoomContext(styles = styles, colors = colors))

    @Test
    fun `따뜻한 방은 가장 밝은 중립색, 베이지, 그린을 제안한다`() {
        val result = suggest(setOf("White", "Brown"))

        assertThat(result.map { it.role to it.color }).containsExactly(
            PaletteRole.TONAL to "White",
            PaletteRole.SOFT_CONTRAST to "Beige",
            PaletteRole.ACCENT to "Green",
        )
    }

    @Test
    fun `차가운 방은 그레이 계열 대비와 블루 포인트를 제안한다`() {
        val result = suggest(setOf("White", "Gray", "Black"))

        // Gray·Black은 이미 공간에 있고 White는 톤 맞춤으로 썼으므로, 대비 중립색은 건너뛴다
        assertThat(result.map { it.color }).containsExactly("White", "Blue")
    }

    @Test
    fun `공간에 유채색이 있으면 그 색을 포인트로 반복한다`() {
        val result = suggest(setOf("Beige", "Brown", "Blue"))

        assertThat(result.last()).isEqualTo(
            ColorSuggestion(PaletteRole.ACCENT, "Blue", "공간에 있는 Blue 포인트를 침구로 한 번 더 이어 줘요"),
        )
    }

    @Test
    fun `유채색이 없으면 스타일 대표 색을 포인트로 쓴다`() {
        val result = suggest(setOf("White", "Beige"), styles = setOf("Bohemian"))

        assertThat(result.single { it.role == PaletteRole.ACCENT }.color).isEqualTo("Orange")
    }

    @Test
    fun `미니멀 공간은 포인트 색 없이 중립색만 제안한다`() {
        val result = suggest(setOf("White", "Brown"), styles = setOf("Minimalist"))

        assertThat(result.map { it.role }).doesNotContain(PaletteRole.ACCENT)
    }

    @Test
    fun `색 정보가 없어도 기본 제안을 한다`() {
        val result = suggest(emptySet())

        assertThat(result.first().color).isEqualTo("White")
        assertThat(result.map { it.color }).doesNotHaveDuplicates()
    }
}
