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

    private val bed = RoomFurniture("Beds", box = listOf(0.1, 0.5, 0.8, 0.95))
    private val lamp = RoomFurniture("Table Lamps")

    @Test
    fun `가구가 어느 사진에서 나왔는지 저장했다가 그대로 읽고, 예전 줄(출처 없음)도 읽는다`() {
        val analysis = newAnalysis()
        val shelf = RoomFurniture("Bookcases", box = listOf(0.2, 0.1, 0.4, 0.6), source = "mood")

        analysis.complete(RoomProfile(furniture = listOf(bed.copy(source = "room"), shelf)))

        assertThat(analysis.profile()!!.furniture.map { it.source }).containsExactly("room", "mood")
        assertThat(RoomFurniture.decode("Beds|Brown||Wood|0.1;0.5;0.8;0.95")!!.source).isNull()
    }

    @Test
    fun `가구별 벡터는 가구 순서대로 꺼낼 수 있고, 없는 가구는 null`() {
        val analysis = newAnalysis()

        analysis.complete(RoomProfile(furniture = listOf(bed, lamp)), furnitureEmbeddings = listOf(floatArrayOf(0.6f, 0.8f), null))

        assertThat(analysis.furnitureEmbedding(0)).containsExactly(0.6f, 0.8f)
        assertThat(analysis.furnitureEmbedding(1)).isNull()
        assertThat(analysis.furnitureEmbedding(2)).isNull()
    }

    @Test
    fun `가구 벡터 개수가 가구 수와 다르거나 숫자가 아니면 거절한다`() {
        assertThatThrownBy {
            newAnalysis().complete(RoomProfile(furniture = listOf(bed, lamp)), furnitureEmbeddings = listOf(floatArrayOf(1f)))
        }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy {
            newAnalysis().complete(RoomProfile(furniture = listOf(bed)), furnitureEmbeddings = listOf(floatArrayOf(Float.NaN)))
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `분석 전에는 가구 벡터가 없고, 가구 벡터 없이 완료해도 된다`() {
        assertThat(newAnalysis().furnitureEmbedding(0)).isNull()

        val analysis = newAnalysis().apply { complete(RoomProfile(furniture = listOf(bed))) }
        assertThat(analysis.furnitureEmbedding(0)).isNull()
    }

    @Test
    fun `완료된 분석은 다시 완료하거나 실패로 바꿀 수 없다`() {
        val analysis = newAnalysis()
        analysis.complete(RoomProfile())

        assertThatThrownBy { analysis.complete(RoomProfile()) }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy { analysis.fail("늦은 실패") }.isInstanceOf(IllegalStateException::class.java)
    }
}
