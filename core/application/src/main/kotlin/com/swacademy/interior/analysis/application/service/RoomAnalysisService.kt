package com.swacademy.interior.analysis.application.service

import com.swacademy.interior.analysis.application.port.`in`.DiscardRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.FindInPhotoUseCase
import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.`in`.RecordRoomAnalysisResultUseCase
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisCommand
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.out.AnalysisJobQueuePort
import com.swacademy.interior.analysis.application.port.out.MySpaceRepository
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.RoomProfile
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

@Service
@Transactional
class RoomAnalysisService(
    private val repository: RoomAnalysisRepository,
    private val photoStorage: PhotoStoragePort,
    private val jobQueue: AnalysisJobQueuePort,
    /** 누군가의 내 공간인 분석은 지우지 않는다 (보드에서 실제 집 사진을 빼도 내 공간에는 남게). 테스트는 비워도 된다 */
    private val mySpaces: MySpaceRepository? = null,
) : RequestRoomAnalysisUseCase, GetRoomAnalysisUseCase, RecordRoomAnalysisResultUseCase, DiscardRoomAnalysisUseCase, FindInPhotoUseCase {

    override fun request(command: RequestRoomAnalysisCommand): RoomAnalysis {
        validate(command.roomPhoto, "공간 사진")
        command.moodPhoto?.let { validate(it, "분위기 사진") }

        val id = RoomAnalysis.newId()
        val roomPath = store(id, PhotoKind.ROOM, command.roomPhoto, "공간 사진")
        val moodPath = command.moodPhoto?.let { store(id, PhotoKind.MOOD, it, "분위기 사진") }
        val analysis = repository.save(RoomAnalysis.request(id, roomPath, moodPath, space = command.space, audience = command.audience))

        // 워커가 아직 커밋되지 않은 작업을 읽지 않도록, 커밋이 끝난 뒤에 큐에 넣는다
        afterCommit { jobQueue.enqueue(id) }
        return analysis
    }

    @Transactional(readOnly = true)
    override fun get(analysisId: String): RoomAnalysis = load(analysisId)

    override fun markProcessing(analysisId: String) = load(analysisId).startProcessing()

    override fun complete(analysisId: String, profile: RoomProfile, embedding: FloatArray?, furnitureEmbeddings: List<FloatArray?>) =
        load(analysisId).complete(profile, embedding, furnitureEmbeddings = furnitureEmbeddings)

    override fun fail(analysisId: String, reason: String) = load(analysisId).fail(reason)

    override fun addFound(analysisId: String, piece: RoomFurniture, embedding: FloatArray?): Int =
        load(analysisId).addFoundPiece(piece, embedding)

    override fun findMissed(analysisId: String, category: String) = load(analysisId).markFindMissed(category)

    override fun find(analysisId: String, category: String): Int? {
        require(CATEGORY_NAME.matches(category)) { "품목 이름이 올바르지 않습니다" }
        val analysis = load(analysisId)
        check(analysis.isDone()) { "사진 분석이 끝난 뒤에 찾을 수 있어요" }
        val existing = analysis.profile()!!.furniture.indexOfFirst { it.category == category && it.box != null }
        if (existing >= 0) return existing
        analysis.retryFind(category)
        jobQueue.enqueueFind(analysisId, category)
        return null
    }

    override fun discard(analysisId: String) {
        if (mySpaces?.existsByAnalysisId(analysisId) == true) return
        val analysis = repository.findById(analysisId) ?: return
        repository.delete(analysis)
        // 커밋 전에 파일을 지우면, 롤백됐을 때 기록만 남고 사진이 없는 상태가 된다
        afterCommit { photoStorage.deleteAll(analysisId) }
    }

    private fun load(analysisId: String): RoomAnalysis =
        repository.findById(analysisId) ?: throw RoomAnalysisException.NotFound(analysisId)

    private fun validate(photo: PhotoUpload, label: String) {
        if (photo.bytes.isEmpty()) throw RoomAnalysisException.InvalidPhoto("$label 파일이 비어 있습니다")
        if (photo.bytes.size > MAX_PHOTO_BYTES) throw RoomAnalysisException.InvalidPhoto("$label 는 10MB 이하여야 합니다")
        if (photo.contentType !in ALLOWED_TYPES) {
            throw RoomAnalysisException.InvalidPhoto("$label 는 JPEG, PNG, WEBP만 올릴 수 있습니다")
        }
    }

    /** 저장소는 위치 정보를 지우려고 사진을 다시 그리는데, 그때 읽을 수 없는 파일이면 여기서 거절한다 */
    private fun store(id: String, kind: PhotoKind, photo: PhotoUpload, label: String): String =
        try {
            photoStorage.store(id, kind, photo)
        } catch (e: IllegalArgumentException) {
            throw RoomAnalysisException.InvalidPhoto("$label 을(를) 읽을 수 없습니다. JPEG·PNG·WebP 사진인지 확인해 주세요")
        }

    private fun afterCommit(action: () -> Unit) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() = action()
            })
        } else {
            action()
        }
    }

    companion object {
        private const val MAX_PHOTO_BYTES = 10 * 1024 * 1024
        private val ALLOWED_TYPES = setOf("image/jpeg", "image/png", "image/webp")
        /** 카탈로그 품목 이름 모양 (예: "Comforter Sets", "Table & Chair Sets") */
        private val CATEGORY_NAME = Regex("^[A-Za-z][A-Za-z &-]{1,40}$")
    }
}
