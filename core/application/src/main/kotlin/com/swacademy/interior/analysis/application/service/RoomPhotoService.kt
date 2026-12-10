package com.swacademy.interior.analysis.application.service

import com.swacademy.interior.analysis.application.port.`in`.GetRoomPhotoUseCase
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.ProtectedPhotoPort
import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class RoomPhotoService(
    private val repository: RoomAnalysisRepository,
    private val photoStorage: PhotoStoragePort,
    private val protectedPhotos: ProtectedPhotoPort,
) : GetRoomPhotoUseCase {

    override fun photo(analysisId: String, kind: PhotoKind): StoredPhoto {
        val analysis = repository.findById(analysisId) ?: throw RoomAnalysisException.NotFound(analysisId)
        // 보드 사진은 "없는 사진"과 똑같이 답한다 (있는지조차 알리지 않게)
        if (protectedPhotos.isProtected(analysisId)) throw RoomAnalysisException.PhotoNotFound(analysisId, kind.fileStem)
        val path = when (kind) {
            PhotoKind.ROOM -> analysis.roomPhotoPath
            PhotoKind.MOOD -> analysis.moodPhotoPath
        } ?: throw RoomAnalysisException.PhotoNotFound(analysisId, kind.fileStem)
        return photoStorage.read(path) ?: throw RoomAnalysisException.PhotoNotFound(analysisId, kind.fileStem)
    }
}
