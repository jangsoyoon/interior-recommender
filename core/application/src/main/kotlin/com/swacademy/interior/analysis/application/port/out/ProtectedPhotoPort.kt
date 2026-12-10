package com.swacademy.interior.analysis.application.port.out

/**
 * 다른 곳의 공개 규칙을 따라야 하는 사진인지 (지금은 추구미 보드에 붙은 사진).
 * 그런 사진은 분석 id만으로 내주면 비공개 보드의 사진이 새어 나갈 수 있다.
 */
fun interface ProtectedPhotoPort {
    fun isProtected(analysisId: String): Boolean
}
