package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class BeddingColorPolicyTest {

    private fun suggest(colors: Set<String>, styles: Set<String> = emptySet(), accents: Set<String> = emptySet()) =
        BeddingColorPolicy.suggest(RoomContext(styles = styles, colors = colors, accentColors = accents))

    @Test
    fun `소품의 포인트 색이 있으면 그 색을 포인트로 제안한다`() {
        // 흰 방 + 테라코타 시트·세이지 쿠션·핑크 커튼 분위기 사진 (실제 사례)
        val result = suggest(setOf("Brown", "Gray", "White", "Beige"), setOf("Minimalist", "Casual"), setOf("Orange", "Green", "Pink"))

        assertThat(result.map { it.role to it.color }).containsExactly(
            PaletteRole.TONAL to "White",
            PaletteRole.SOFT_CONTRAST to "Beige",
            PaletteRole.ACCENT to "Green",
        )
    }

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

        // 대비 후보(Gray·White·Black)가 모두 공간에 있으면 톤 맞춤(White)과 다른 첫 색(Gray)을 고른다
        assertThat(result.map { it.color }).containsExactly("White", "Gray", "Blue")
    }

    @Test
    fun `따뜻한 중립색이 방에 다 있어도 부드러운 대비를 빠뜨리지 않는다`() {
        // 실제 침실 사진 + 분위기 사진 분석 결과. 예전에는 톤 맞춤 White 하나만 남았다
        val result = suggest(setOf("Brown", "Gray", "White", "Beige"), styles = setOf("Minimalist", "Casual"))

        assertThat(result.map { it.role to it.color }).containsExactly(
            PaletteRole.TONAL to "White",
            PaletteRole.SOFT_CONTRAST to "Beige",
        )
    }

    @Test
    fun `미니멀 공간이라도 공간에 유채색이 있으면 그 색을 포인트로 이어 준다`() {
        val result = suggest(setOf("White", "Beige", "Green"), styles = setOf("Minimalist"))

        assertThat(result.single { it.role == PaletteRole.ACCENT }.color).isEqualTo("Green")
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
    fun `미니멀 공간에 유채색이 없으면 기본 포인트 색을 넣지 않는다`() {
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
