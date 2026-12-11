package com.swacademy.interior.analysis.application.service

import com.swacademy.interior.analysis.application.port.`in`.GuessSpaceUseCase
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.out.SpaceGuessPort
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.SpaceType
import org.springframework.stereotype.Service

@Service
class GuessSpaceService(
    private val guesser: SpaceGuessPort,
) : GuessSpaceUseCase {

    override fun guess(photo: PhotoUpload): SpaceType? {
        if (photo.bytes.isEmpty()) throw RoomAnalysisException.InvalidPhoto("사진 파일이 비어 있습니다")
        // 화면이 긴 변 768px 로 줄여 보낸다. 원본을 그대로 보내도 모델 비용이 커지지 않게 막아 둔다
        if (photo.bytes.size > MAX_BYTES) throw RoomAnalysisException.InvalidPhoto("사진은 2MB 이하로 줄여서 보내 주세요")
        val type = photo.contentType?.takeIf { it in IMAGE_TYPES } ?: throw RoomAnalysisException.InvalidPhoto("JPG·PNG·WEBP 사진만 알아볼 수 있습니다")
        if (!guesser.isEnabled()) return null
        return guesser.guess(photo.bytes, type)
    }

    companion object {
        const val MAX_BYTES = 2 * 1024 * 1024
        val IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp")
    }
}
