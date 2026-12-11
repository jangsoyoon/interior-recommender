package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class CategoryDiversityTest {
    private val bed = Category("Beds")
    private val desk = Category("Desks")
    private val lamp = Category("Ceiling Lights")

    @Test
    fun `점수 순서를 지키며 품목마다 perCategory 개까지 앞에 둔다`() {
        val ranked = listOf("b1" to bed, "b2" to bed, "b3" to bed, "d1" to desk, "l1" to lamp)

        val picked = CategoryDiversity.pick(ranked, { it.second }, limit = 4, perCategory = 2)

        assertThat(picked.map { it.first }).containsExactly("b1", "b2", "d1", "l1")
    }

    @Test
    fun `모자라면 넘친 것을 점수 순으로 채운다`() {
        val ranked = listOf("b1" to bed, "b2" to bed, "b3" to bed, "d1" to desk)

        val picked = CategoryDiversity.pick(ranked, { it.second }, limit = 4, perCategory = 1)

        assertThat(picked.map { it.first }).containsExactly("b1", "d1", "b2", "b3")
    }
}
