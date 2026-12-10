package com.swacademy.interior.board.application.service

import com.swacademy.interior.analysis.application.port.out.ProtectedPhotoPort
import com.swacademy.interior.board.application.port.out.BoardRepository
import org.springframework.stereotype.Component

/** 보드에 붙은 추구미 사진은 보드 사진 API(주인·공개 여부 확인)로만 내준다 */
@Component
class BoardPhotoProtection(private val boards: BoardRepository) : ProtectedPhotoPort {
    override fun isProtected(analysisId: String): Boolean = boards.existsByPhotosAnalysisId(analysisId)
}
