package com.swacademy.interior.common.web

import org.springframework.http.HttpStatus

/**
 * API 에러 코드. 코드는 중복 없이 도메인별 접두어 + 번호로 관리한다.
 * 클라이언트는 메시지가 아니라 code로 분기한다.
 */
enum class ErrorCode(val code: String, val status: HttpStatus, val title: String) {
    INVALID_REQUEST("COMMON-400", HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다"),
    INTERNAL_ERROR("COMMON-500", HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다"),

    PRODUCT_NOT_FOUND("REC-404-001", HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다"),
    NO_COMPLEMENT_CATEGORY("REC-422-001", HttpStatus.UNPROCESSABLE_ENTITY, "함께 추천할 품목이 없습니다"),
}
