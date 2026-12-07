package com.swacademy.interior.board.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Test

class HomeMatchingTest {

    private fun look(styles: Set<String>, palette: Set<String>, space: SpaceType? = SpaceType.BEDROOM, image: FloatArray? = null) =
        HomeLook(space, styles, palette, image)

    @Test
    fun `사진 속 가구 품목으로 공간 종류를 짐작한다`() {
        assertThat(SpaceType.guess(listOf("Beds", "Nightstands", "Desk Chairs"))).isEqualTo(SpaceType.BEDROOM)
        assertThat(SpaceType.guess(listOf("Tables", "Chairs"))).isEqualTo(SpaceType.DINING)
        assertThat(SpaceType.guess(listOf("Wall Art"))).isNull()
    }

    @Test
    fun `스타일과 색의 겹침으로 무엇이 다른지 가른다`() {
        val mine = look(setOf("Minimalist"), setOf("Brown", "White"))

        assertThat(HomeMatching.compare(mine, look(setOf("Minimalist"), setOf("Brown", "White"))).difference)
            .isEqualTo(LookDifference.SAME_FEEL)
        assertThat(HomeMatching.compare(mine, look(setOf("Minimalist"), setOf("Green", "Black"))).difference)
            .isEqualTo(LookDifference.ONLY_COLOR)
        assertThat(HomeMatching.compare(mine, look(setOf("Japandi"), setOf("Brown", "White"))).difference)
            .isEqualTo(LookDifference.ONLY_STYLE)
        assertThat(HomeMatching.compare(mine, look(setOf("Modern"), setOf("Black"))).difference)
            .isEqualTo(LookDifference.BOTH)
    }

    @Test
    fun `두 집 모두 사진 벡터가 있으면 비슷함은 사진 70퍼센트, 태그 30퍼센트다`() {
        val mine = look(setOf("Minimalist"), setOf("White"), image = floatArrayOf(1f, 0f))
        val theirs = look(setOf("Minimalist"), setOf("White"), image = floatArrayOf(0f, 1f))  // 사진은 직각(0), 태그는 같음(1)

        assertThat(HomeMatching.compare(mine, theirs).similarity).isCloseTo(0.3, within(1e-9))
        assertThat(HomeMatching.compare(mine, look(setOf("Minimalist"), setOf("White"))).similarity).isCloseTo(1.0, within(1e-9))
    }

    @Test
    fun `공간 종류가 다르면 고르지 않고, 모르면 비교한다`() {
        val mine = look(setOf("Minimalist"), setOf("White"))
        val dining = look(setOf("Modern"), setOf("Black"), space = SpaceType.DINING)
        val unknown = look(setOf("Modern"), setOf("Black"), space = null)

        val picked = HomeMatching.pick(mine, listOf(dining, unknown), { it }, HomeFeedMode.DIFFERENT, 10)

        assertThat(picked.map { it.first }).containsExactly(unknown)
    }
}
