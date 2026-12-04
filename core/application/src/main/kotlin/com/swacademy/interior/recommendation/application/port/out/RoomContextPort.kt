package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.RoomContext

/**
 * 사용자 공간 속성 조회. 공간 분석은 다른 맥락(analysis)이라, 추천은 이 포트로만 결과를 받는다.
 * 구현은 실행 모듈(bootstrap)에서 두 맥락을 이어 준다.
 */
interface RoomContextPort {
    /** 분석이 끝났으면 공간 속성, 아직 진행 중이거나 실패했으면 null. 없는 분석 번호면 예외 */
    fun findCompleted(analysisId: String): RoomContext?
}
