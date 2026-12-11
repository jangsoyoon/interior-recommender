package com.swacademy.interior.analysis.application.port.out

import com.swacademy.interior.analysis.domain.SpaceType

/**
 * 사진 한 장을 보고 무슨 공간인지 빠르게 알아본다 (시작 화면 3단계를 미리 골라 두려고).
 * 확실하지 않거나 알아볼 수 없으면(모델이 꺼져 있음·호출 실패) null. 틀릴 수 있어 화면이 사용자에게 확인받는다
 */
interface SpaceGuessPort {
    fun isEnabled(): Boolean

    fun guess(image: ByteArray, contentType: String): SpaceType?
}
