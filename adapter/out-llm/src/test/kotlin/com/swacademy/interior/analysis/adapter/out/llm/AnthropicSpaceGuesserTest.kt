package com.swacademy.interior.analysis.adapter.out.llm

import com.swacademy.interior.analysis.domain.SpaceType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AnthropicSpaceGuesserTest {
    @Test
    fun `답에서 처음 나온 공간 낱말로 공간 종류를 읽고, other 나 모르는 말이면 모른다고 한다`() {
        assertThat(AnthropicSpaceGuesser.parse("bedroom")).isEqualTo(SpaceType.BEDROOM)
        assertThat(AnthropicSpaceGuesser.parse(" Living.")).isEqualTo(SpaceType.LIVING)
        assertThat(AnthropicSpaceGuesser.parse("workspace\n")).isEqualTo(SpaceType.WORKSPACE)
        assertThat(AnthropicSpaceGuesser.parse("other")).isNull()
        assertThat(AnthropicSpaceGuesser.parse("bathroom")).isNull()
        assertThat(AnthropicSpaceGuesser.parse("")).isNull()
        assertThat(AnthropicSpaceGuesser.parse("**Bedroom**")).isEqualTo(SpaceType.BEDROOM)
        assertThat(AnthropicSpaceGuesser.parse("It looks like a dining room")).isEqualTo(SpaceType.DINING)
    }
}
