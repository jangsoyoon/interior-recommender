package com.swacademy.interior.analysis.application

import com.swacademy.interior.analysis.application.port.`in`.GetRoomPhotoUseCase
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisCommand
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.out.AnalysisJobQueuePort
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.ProtectedPhotoPort
import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.application.service.RoomAnalysisService
import com.swacademy.interior.analysis.application.service.RoomPhotoService
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 결과 화면을 새로고침해도 올린 사진을 다시 받는다. UseCase 인터페이스 기준으로만 테스트한다. */
class RoomPhotoUseCaseTest {

    private val repository = PhotoTestAnalysisRepository()
    private val storage = BytesPhotoStorage()
    private val protectedIds = mutableSetOf<String>()

    private val request: RequestRoomAnalysisUseCase = RoomAnalysisService(repository, storage, NoQueue)
    private val photos: GetRoomPhotoUseCase =
        RoomPhotoService(repository, storage, ProtectedPhotoPort { it in protectedIds })

    private fun jpeg(marker: Byte) = PhotoUpload("p.jpg", "image/jpeg", ByteArray(50) { marker })

    @Test
    fun `올린 공간 사진과 분위기 사진을 그대로 다시 받는다`() {
        val analysis = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg(1), moodPhoto = jpeg(2)))

        val room = photos.photo(analysis.id, PhotoKind.ROOM)
        val mood = photos.photo(analysis.id, PhotoKind.MOOD)

        assertThat(room.bytes).containsOnly(1)
        assertThat(room.contentType).isEqualTo("image/jpeg")
        assertThat(mood.bytes).containsOnly(2)
    }

    @Test
    fun `분위기 사진을 올리지 않았으면 분위기 사진은 없다`() {
        val analysis = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg(1)))

        assertThatThrownBy { photos.photo(analysis.id, PhotoKind.MOOD) }
            .isInstanceOf(RoomAnalysisException.PhotoNotFound::class.java)
    }

    @Test
    fun `없는 분석이면 NotFound`() {
        assertThatThrownBy { photos.photo("no-such-analysis", PhotoKind.ROOM) }
            .isInstanceOf(RoomAnalysisException.NotFound::class.java)
    }

    @Test
    fun `파일이 지워졌으면 PhotoNotFound`() {
        val analysis = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg(1)))
        storage.deleteAll(analysis.id)

        assertThatThrownBy { photos.photo(analysis.id, PhotoKind.ROOM) }
            .isInstanceOf(RoomAnalysisException.PhotoNotFound::class.java)
    }

    @Test
    fun `보드처럼 다른 공개 규칙을 따르는 사진은 없는 사진처럼 답한다`() {
        val analysis = request.request(RequestRoomAnalysisCommand(roomPhoto = jpeg(1)))
        protectedIds += analysis.id

        assertThatThrownBy { photos.photo(analysis.id, PhotoKind.ROOM) }
            .isInstanceOf(RoomAnalysisException.PhotoNotFound::class.java)
    }
}

private class PhotoTestAnalysisRepository : RoomAnalysisRepository {
    private val store = mutableMapOf<String, RoomAnalysis>()
    override fun save(analysis: RoomAnalysis): RoomAnalysis = analysis.also { store[it.id] = it }
    override fun findById(id: String): RoomAnalysis? = store[id]
    override fun delete(analysis: RoomAnalysis) {
        store.remove(analysis.id)
    }
}

private class BytesPhotoStorage : PhotoStoragePort {
    private val files = mutableMapOf<String, ByteArray>()

    override fun store(analysisId: String, kind: PhotoKind, photo: PhotoUpload): String =
        "/mem/$analysisId/${kind.fileStem}.jpg".also { files[it] = photo.bytes }

    override fun read(path: String): StoredPhoto? = files[path]?.let { StoredPhoto(it, "image/jpeg") }

    override fun deleteAll(analysisId: String) {
        files.keys.removeIf { it.startsWith("/mem/$analysisId/") }
    }
}

private object NoQueue : AnalysisJobQueuePort {
    override fun enqueue(analysisId: String) = Unit
    override fun enqueueFind(analysisId: String, category: String) = Unit
}
