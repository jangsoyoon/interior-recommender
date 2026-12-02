package com.swacademy.interior.analysis.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class RoomFurnitureTest {

    private val bed = RoomFurniture(
        category = "Beds",
        colors = setOf("Brown", "Beige"),
        finishes = setOf("Light Wood"),
        materials = setOf("Wood", "Natural Fiber"),
        box = listOf(0.05, 0.55, 0.85, 0.9),
    )

    @Test
    fun `포인트 색과 가구별 속성이 분석 결과로 저장되고 그대로 돌아온다`() {
        val analysis = RoomAnalysis.request(RoomAnalysis.newId(), "/photos/room.jpg", null)
        val lamp = RoomFurniture("String Lights", materials = setOf("Metal"))

        analysis.complete(RoomProfile(styles = setOf("Minimalist"), accentColors = setOf("Green", "Orange"), furniture = listOf(bed, lamp)))

        val profile = analysis.profile()!!
        assertThat(profile.accentColors).containsExactlyInAnyOrder("Green", "Orange")
        assertThat(profile.furniture).containsExactly(bed, lamp)
    }

    @Test
    fun `읽을 수 없는 가구 줄은 버린다`() {
        assertThat(RoomFurniture.decode("Beds|Brown||Wood|0.9;0.1;0.2;0.3")).isNull()  // x0 > x1
        assertThat(RoomFurniture.decode("|Brown||Wood|")).isNull()                     // 품목 없음
        assertThat(RoomFurniture.decode(bed.encode())).isEqualTo(bed)
    }

    @Test
    fun `가구 위치는 0에서 1 사이의 네 값이어야 한다`() {
        assertThatThrownBy { RoomFurniture("Beds", box = listOf(0.1, 0.2, 1.4, 0.9)) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { RoomFurniture("Beds", box = listOf(0.1, 0.2)) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
