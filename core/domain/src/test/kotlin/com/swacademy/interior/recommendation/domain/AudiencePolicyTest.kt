package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AudiencePolicyTest {

    private fun product(audience: Audience) =
        Product(ProductId(audience.name), "p", Category("Bookcases"), ProductAttributes(), reviewCount = 1, audience = audience)

    private val adult = product(Audience.ADULT)
    private val kids = product(Audience.KIDS)
    private val baby = product(Audience.BABY)

    @Test
    fun `어른 방에는 어른용 상품만 들어간다`() {
        assertThat(listOf(adult, kids, baby).filter { AudiencePolicy.allows(Audience.ADULT, it) }).containsExactly(adult)
    }

    @Test
    fun `아이 방에는 아이용과 어른용이 들어가고 아기용은 빠진다`() {
        assertThat(listOf(adult, kids, baby).filter { AudiencePolicy.allows(Audience.KIDS, it) }).containsExactly(adult, kids)
    }

    @Test
    fun `아기 방에는 아기용과 어른용이 들어가고 아이용은 빠진다`() {
        assertThat(listOf(adult, kids, baby).filter { AudiencePolicy.allows(Audience.BABY, it) }).containsExactly(adult, baby)
    }

    @Test
    fun `방 종류에 맞는 전용 상품에만 점수를 더한다`() {
        val base = ScoreBreakdown(listOf(ScoreComponent(ScoreKind.STYLE, 3.0, "스타일")))

        assertThat(AudiencePolicy.adjust(Audience.KIDS, kids, base).total()).isEqualTo(3.0 + AudiencePolicy.BONUS)
        assertThat(AudiencePolicy.adjust(Audience.KIDS, kids, base).reasons()).contains("아이 방용")
        assertThat(AudiencePolicy.adjust(Audience.KIDS, adult, base).total()).isEqualTo(3.0)
        assertThat(AudiencePolicy.adjust(Audience.ADULT, adult, base).total()).isEqualTo(3.0)
    }

    @Test
    fun `모르는 값은 어른용으로 읽는다`() {
        assertThat(Audience.of("kids")).isEqualTo(Audience.KIDS)
        assertThat(Audience.of(" BABY ")).isEqualTo(Audience.BABY)
        assertThat(Audience.of(null)).isEqualTo(Audience.ADULT)
        assertThat(Audience.of("teen")).isEqualTo(Audience.ADULT)
    }
}
