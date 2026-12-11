package com.swacademy.interior.analysis.application.port.`in`

import com.swacademy.interior.analysis.domain.SpaceType

/**
 * 시작 화면 1단계에서 공간 사진을 고르자마자 무슨 공간인지 알아본다. 저장하지 않는다 (사진은 이 요청에서만 쓴다).
 * 모르면 null: 화면은 미리 고르지 않고 사용자가 고르게 둔다
 */
fun interface GuessSpaceUseCase {
    fun guess(photo: PhotoUpload): SpaceType?
}
