package com.swacademy.interior.analysis.application

import com.swacademy.interior.analysis.application.port.`in`.DiscardRoomAnalysisUseCase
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
import com.swacademy.interior.analysis.domain.RoomProfile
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

    private fun jpeg() = PhotoUpload("room.jpg", "image/jpeg", ByteArray(100) { 1 })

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
    override fun enqueue(analysisId: String) {
        enqueued += analysisId
    }
}
