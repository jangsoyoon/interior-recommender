package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.domain.AnalysisStatus
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.analysis.domain.RoomProfile
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.support.TransactionTemplate

/** RoomAnalysis 엔티티 매핑(배열 칼럼, enum, 시각)과 Spring Data 저장소를 실제 PostgreSQL에서 확인한다. */
@SpringBootTest(classes = [CatalogPersistenceIntegrationTest.TestApplication::class])
class RoomAnalysisPersistenceIntegrationTest {

    @Autowired lateinit var repository: RoomAnalysisRepository
    @Autowired lateinit var tx: TransactionTemplate

    @Test
    fun `분석 작업을 저장하고 다시 읽는다`() {
        val id = RoomAnalysis.newId()
        repository.save(RoomAnalysis.request(id, "/photos/$id/room.jpg", null))

        val loaded = repository.findById(id)!!

        assertThat(loaded.status).isEqualTo(AnalysisStatus.PENDING)
        assertThat(loaded.roomPhotoPath).isEqualTo("/photos/$id/room.jpg")
        assertThat(loaded.profile()).isNull()
    }

    @Test
    fun `완료 처리한 공간 속성이 배열 칼럼으로 저장된다`() {
        val id = RoomAnalysis.newId()
        repository.save(RoomAnalysis.request(id, "/photos/$id/room.jpg", "/photos/$id/mood.jpg"))

        tx.executeWithoutResult {
            repository.findById(id)!!.complete(
                RoomProfile(styles = setOf("Farmhouse"), colors = setOf("White", "Brown"), materials = setOf("Wood"))
            )
        }

        val done = repository.findById(id)!!
        assertThat(done.status).isEqualTo(AnalysisStatus.DONE)
        assertThat(done.profile()!!.colors).containsExactlyInAnyOrder("White", "Brown")
        assertThat(done.completedAt).isNotNull()
    }

    @Test
    fun `포인트 색과 가구별 속성이 배열 칼럼으로 저장된다`() {
        val id = RoomAnalysis.newId()
        repository.save(RoomAnalysis.request(id, "/photos/$id/room.jpg", "/photos/$id/mood.jpg"))
        val bed = RoomFurniture("Beds", setOf("Brown"), setOf("Dark Wood"), setOf("Wood"), listOf(0.05, 0.5, 0.9, 0.95))

        tx.executeWithoutResult {
            repository.findById(id)!!.complete(RoomProfile(accentColors = setOf("Green", "Orange"), furniture = listOf(bed)))
        }

        val profile = repository.findById(id)!!.profile()!!
        assertThat(profile.accentColors).containsExactlyInAnyOrder("Green", "Orange")
        assertThat(profile.furniture).containsExactly(bed)
    }

    @Test
    fun `가구별 잘라낸 사진 벡터가 가구 순서대로 저장된다`() {
        val id = RoomAnalysis.newId()
        repository.save(RoomAnalysis.request(id, "/photos/$id/room.jpg", null))
        val chair = RoomFurniture("Chairs", box = listOf(0.1, 0.4, 0.3, 0.9))
        val lamp = RoomFurniture("Table Lamps")
        val vector = FloatArray(512) { it / 512f }

        tx.executeWithoutResult {
            repository.findById(id)!!.complete(RoomProfile(furniture = listOf(chair, lamp)), furnitureEmbeddings = listOf(vector, null))
        }

        val loaded = repository.findById(id)!!
        assertThat(loaded.furnitureEmbedding(0)).containsExactly(*vector)
        assertThat(loaded.furnitureEmbedding(1)).isNull()
    }

    @Test
    fun `없는 분석은 null이다`() {
        assertThat(repository.findById("nope")).isNull()
    }

    @Test
    fun `공간 사진 벡터를 저장하고 그대로 돌려받는다`() {
        val id = RoomAnalysis.newId()
        repository.save(RoomAnalysis.request(id, "/photos/$id/room.jpg", null))
        val vector = floatArrayOf(0.1f, -0.25f, 0.5f, 0.75f)

        tx.executeWithoutResult { repository.findById(id)!!.complete(RoomProfile(styles = setOf("Modern")), vector) }

        assertThat(repository.findById(id)!!.imageEmbedding()).containsExactly(*vector)
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { "jdbc:tc:postgresql:16-alpine:///interior" }
        }
    }
}
