package com.swacademy.interior.analysis.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class RoomAnalysisTest {

    private fun newAnalysis() = RoomAnalysis.request("A1", "/photos/A1/room.jpg", null)

    @Test
    fun `요청 직후에는 대기 상태이고 공간 속성이 없다`() {
        val analysis = newAnalysis()

        assertThat(analysis.status).isEqualTo(AnalysisStatus.PENDING)
        assertThat(analysis.profile()).isNull()
    }

    @Test
    fun `분석이 끝나면 공간 속성을 돌려준다`() {
        val analysis = newAnalysis()
        analysis.startProcessing()

        analysis.complete(RoomProfile(styles = setOf("Farmhouse"), colors = setOf("White", "Brown")))

        assertThat(analysis.isDone()).isTrue()
        assertThat(analysis.profile()!!.colors).containsExactlyInAnyOrder("White", "Brown")
        assertThat(analysis.completedAt).isNotNull()
    }

    @Test
    fun `시작 알림 없이 바로 완료할 수 있다`() {
        val analysis = newAnalysis()

        analysis.complete(RoomProfile(styles = setOf("Modern")))

        assertThat(analysis.status).isEqualTo(AnalysisStatus.DONE)
    }

    @Test
    fun `실패하면 이유를 남기고 공간 속성은 없다`() {
        val analysis = newAnalysis()

        analysis.fail("이미지를 열 수 없습니다")

        assertThat(analysis.status).isEqualTo(AnalysisStatus.FAILED)
        assertThat(analysis.failureReason).isEqualTo("이미지를 열 수 없습니다")
        assertThat(analysis.profile()).isNull()
    }

    @Test
    fun `완료된 분석은 다시 완료하거나 실패로 바꿀 수 없다`() {
        val analysis = newAnalysis()
        analysis.complete(RoomProfile())

        assertThatThrownBy { analysis.complete(RoomProfile()) }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy { analysis.fail("늦은 실패") }.isInstanceOf(IllegalStateException::class.java)
    }
}
