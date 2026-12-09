package com.swacademy.interior.common.web

import org.springframework.http.HttpStatus

/**
 * API 에러 코드. 코드는 중복 없이 도메인별 접두어 + 번호로 관리한다.
 * 클라이언트는 메시지가 아니라 code로 분기한다.
 */
enum class ErrorCode(val code: String, val status: HttpStatus, val title: String) {
    INVALID_REQUEST("COMMON-400", HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다"),
    INVALID_STATE("COMMON-409", HttpStatus.CONFLICT, "지금 상태에서는 처리할 수 없는 요청입니다"),
    PAYLOAD_TOO_LARGE("COMMON-413", HttpStatus.CONTENT_TOO_LARGE, "업로드 크기가 너무 큽니다"),
    INTERNAL_ERROR("COMMON-500", HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다"),

    PRODUCT_NOT_FOUND("REC-404-001", HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다"),
    NO_COMPLEMENT_CATEGORY("REC-422-001", HttpStatus.UNPROCESSABLE_ENTITY, "함께 추천할 품목이 없습니다"),
    ROOM_NOT_READY("REC-409-001", HttpStatus.CONFLICT, "공간 분석이 아직 끝나지 않았습니다"),
    NO_CANDIDATES("REC-404-002", HttpStatus.NOT_FOUND, "추천할 상품이 없습니다"),

    ANALYSIS_NOT_FOUND("ANA-404-001", HttpStatus.NOT_FOUND, "분석을 찾을 수 없습니다"),
    INVALID_PHOTO("ANA-400-001", HttpStatus.BAD_REQUEST, "사진을 처리할 수 없습니다"),

    MEMBER_NOT_FOUND("MEM-404-001", HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다"),
    MEMBER_WITHDRAWN("MEM-410-001", HttpStatus.GONE, "탈퇴한 회원입니다"),
    MEMBER_CANNOT_FOLLOW_SELF("MEM-400-001", HttpStatus.BAD_REQUEST, "자기 자신은 팔로우할 수 없습니다"),

    AUTH_INVALID_TOKEN("AUTH-401-001", HttpStatus.UNAUTHORIZED, "로그인 정보를 확인할 수 없습니다"),
    AUTH_PROVIDER_DISABLED("AUTH-404-001", HttpStatus.NOT_FOUND, "지금은 쓸 수 없는 로그인 방법입니다"),
    AUTH_REDIRECT_NOT_ALLOWED("AUTH-400-001", HttpStatus.BAD_REQUEST, "허용되지 않은 돌아올 주소입니다"),

    BOARD_NOT_FOUND("BRD-404-001", HttpStatus.NOT_FOUND, "보드를 찾을 수 없습니다"),
    BOARD_PRODUCT_NOT_FOUND("BRD-404-002", HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다"),
    BOARD_NOT_OWNER("BRD-403-001", HttpStatus.FORBIDDEN, "내 보드만 바꿀 수 있습니다"),
    BOARD_PHOTO_NOT_FOUND("BRD-404-003", HttpStatus.NOT_FOUND, "사진을 찾을 수 없습니다"),
    BOARD_PHOTO_NOT_ALLOWED("BRD-400-001", HttpStatus.BAD_REQUEST, "사진은 추구미 보드에만 올릴 수 있습니다"),
    BOARD_PHOTO_NOT_ANALYZED("BRD-409-001", HttpStatus.CONFLICT, "사진 분석이 아직 끝나지 않았습니다"),
    BOARD_PIECE_NOT_FOUND("BRD-404-004", HttpStatus.NOT_FOUND, "사진 속 가구를 찾을 수 없습니다"),
}
