package com.swacademy.interior.analysis.application

import com.swacademy.interior.analysis.application.port.`in`.DiscardRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.FindInPhotoUseCase
import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.`in`.RecordRoomAnalysisResultUseCase
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisCommand
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.out.AnalysisJobQueuePort
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.application.service.RoomAnalysisService
import com.swacademy.interior.analysis.domain.AnalysisStatus
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.analysis.domain.RoomProfile
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.recommendation.domain.Audience
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** UseCase 인터페이스 기준으로만 테스트한다. */
class RoomAnalysisUseCaseTest {

    private val repository = FakeRoomAnalysisRepository()
    private val storage = FakePhotoStorage()
    private val queue = FakeJobQueue()
    private val service = RoomAnalysisService(repository, storage, queue)

    private val request: RequestRoomAnalysisUseCase = service
    private val get: GetRoomAnalysisUseCase = service
    private val record: RecordRoomAnalysisResultUseCase = service
    private val discard: DiscardRoomAnalysisUseCase = service
    private val findInPhoto: FindInPhotoUseCase = service

    private fun jpeg() = PhotoUpload("room.jpg", "image/jpeg", ByteArray(100) { 1 })

    @Test
    fun `무슨 공간인지와 누가 쓰는지를 받아 두고, 고르지 않으면 비워 둔다`() {
        val dining = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg(), space = SpaceType.DINING, audience = Audience.KIDS)).id
        val plain = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg())).id

        assertThat(get.get(dining).space).isEqualTo(SpaceType.DINING)
        assertThat(get.get(dining).audience).isEqualTo(Audience.KIDS)
        assertThat(get.get(plain).space).isNull()
        assertThat(SpaceType.of("living")).isEqualTo(SpaceType.LIVING)
        assertThat(SpaceType.of("")).isNull()
    }

    @Test
    fun `사진에 없는 품목을 찾아 달라 하면 워커에 맡기고, 찾아 온 가구는 분석 끝에 덧붙는다`() {
        val id = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg())).id
        val bed = RoomFurniture("Beds", box = listOf(0.1, 0.5, 0.9, 0.9))
        record.complete(id, RoomProfile(styles = setOf("Modern"), furniture = listOf(bed)))

        assertThat(findInPhoto.find(id, "Beds")).isEqualTo(0)
        assertThat(findInPhoto.find(id, "Comforter Sets")).isNull()
        assertThat(queue.finds).containsExactly(id to "Comforter Sets")

        val index = record.addFound(id, RoomFurniture("Comforter Sets", box = listOf(0.2, 0.5, 0.8, 0.8)), floatArrayOf(0.6f, 0.8f))
        val analysis = get.get(id)

        assertThat(index).isEqualTo(1)
        assertThat(analysis.profile()!!.furniture.map { it.category }).containsExactly("Beds", "Comforter Sets")
        assertThat(analysis.furnitureEmbedding(1)).containsExactly(0.6f, 0.8f)
        assertThat(record.addFound(id, RoomFurniture("Comforter Sets"), null)).isEqualTo(1)
    }

    @Test
    fun `못 찾은 품목은 표시해 두고, 다시 찾아 달라 하면 표시를 지운다`() {
        val id = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg())).id
        record.complete(id, RoomProfile(styles = setOf("Modern")))

        findInPhoto.find(id, "Wall Art")
        record.findMissed(id, "Wall Art")
        assertThat(get.get(id).missedFinds()).containsExactly("Wall Art")

        findInPhoto.find(id, "Wall Art")
        assertThat(get.get(id).missedFinds()).isEmpty()
    }

    @Test
    fun `분석이 끝나기 전에는 품목을 더 찾을 수 없고, 이상한 품목 이름은 거절한다`() {
        val id = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg())).id

        assertThatThrownBy { findInPhoto.find(id, "Comforter Sets") }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy { findInPhoto.find(id, "../etc") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `분석을 요청하면 사진을 저장하고 대기 상태로 큐에 넣는다`() {
        val analysis = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg(), moodPhoto = jpeg()))

        assertThat(analysis.status).isEqualTo(AnalysisStatus.PENDING)
        assertThat(analysis.roomPhotoPath).isEqualTo("/fake/${analysis.id}/room")
        assertThat(analysis.moodPhotoPath).isEqualTo("/fake/${analysis.id}/mood")
        assertThat(queue.enqueued).containsExactly(analysis.id)
    }

    @Test
    fun `이미지가 아닌 파일은 거절하고 큐에 넣지 않는다`() {
        val pdf = PhotoUpload("plan.pdf", "application/pdf", ByteArray(100) { 1 })

        assertThatThrownBy { request.request(RequestRoomAnalysisCommand(roomPhoto = pdf)) }
            .isInstanceOf(RoomAnalysisException.InvalidPhoto::class.java)
        assertThat(queue.enqueued).isEmpty()
    }

    @Test
    fun `빈 파일은 거절한다`() {
        val empty = PhotoUpload("room.jpg", "image/jpeg", ByteArray(0))

        assertThatThrownBy { request.request(RequestRoomAnalysisCommand(roomPhoto = empty)) }
            .isInstanceOf(RoomAnalysisException.InvalidPhoto::class.java)
    }

    @Test
    fun `형식은 이미지라도 실제로 읽을 수 없는 사진이면 거절하고 큐에 넣지 않는다`() {
        storage.unreadable = true

        assertThatThrownBy { request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg())) }
            .isInstanceOf(RoomAnalysisException.InvalidPhoto::class.java)
        assertThat(queue.enqueued).isEmpty()
    }

    @Test
    fun `워커가 완료를 알리면 공간 속성을 조회할 수 있다`() {
        val id = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg())).id

        record.markProcessing(id)
        record.complete(id, RoomProfile(styles = setOf("Farmhouse"), colors = setOf("White")))

        val done = get.get(id)
        assertThat(done.status).isEqualTo(AnalysisStatus.DONE)
        assertThat(done.profile()!!.styles).containsExactly("Farmhouse")
    }

    @Test
    fun `워커가 실패를 알리면 실패 상태와 이유가 남는다`() {
        val id = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg())).id

        record.fail(id, "모델 응답을 해석할 수 없습니다")

        assertThat(get.get(id).failureReason).isEqualTo("모델 응답을 해석할 수 없습니다")
    }

    @Test
    fun `분석을 버리면 기록과 사진 파일이 모두 지워지고, 다시 불러도 괜찮다`() {
        val id = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg(), moodPhoto = jpeg())).id

        discard.discard(id)
        discard.discard(id)

        assertThatThrownBy { get.get(id) }.isInstanceOf(RoomAnalysisException.NotFound::class.java)
        assertThat(storage.deleted).containsExactly(id)
    }

    @Test
    fun `없는 분석을 조회하면 NotFound 예외가 난다`() {
        assertThatThrownBy { get.get("nope") }.isInstanceOf(RoomAnalysisException.NotFound::class.java)
    }
}

private class FakeRoomAnalysisRepository : RoomAnalysisRepository {
    private val store = mutableMapOf<String, RoomAnalysis>()
    override fun save(analysis: RoomAnalysis): RoomAnalysis = analysis.also { store[it.id] = it }
    override fun findById(id: String): RoomAnalysis? = store[id]
    override fun delete(analysis: RoomAnalysis) {
        store.remove(analysis.id)
    }
}

private class FakePhotoStorage : PhotoStoragePort {
    var unreadable = false

    override fun store(analysisId: String, kind: PhotoKind, photo: PhotoUpload): String {
        require(!unreadable) { "읽을 수 없는 사진" }
        return "/fake/$analysisId/${kind.fileStem}"
    }

    override fun read(path: String): StoredPhoto? = null

    val deleted = mutableListOf<String>()
    override fun deleteAll(analysisId: String) {
        deleted += analysisId
    }
}

private class FakeJobQueue : AnalysisJobQueuePort {
    val enqueued = mutableListOf<String>()
    val finds = mutableListOf<Pair<String, String>>()
    override fun enqueue(analysisId: String) {
        enqueued += analysisId
    }
    override fun enqueueFind(analysisId: String, category: String) {
        finds += analysisId to category
    }
}
