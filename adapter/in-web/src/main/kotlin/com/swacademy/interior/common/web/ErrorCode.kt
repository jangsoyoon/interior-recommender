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
    REVIEWER_NOT_FOUND("REC-404-003", HttpStatus.NOT_FOUND, "리뷰어를 찾을 수 없습니다"),

    ANALYSIS_NOT_FOUND("ANA-404-001", HttpStatus.NOT_FOUND, "분석을 찾을 수 없습니다"),
    INVALID_PHOTO("ANA-400-001", HttpStatus.BAD_REQUEST, "사진을 처리할 수 없습니다"),
    ANALYSIS_PHOTO_NOT_FOUND("ANA-404-002", HttpStatus.NOT_FOUND, "사진을 찾을 수 없습니다"),
    MY_SPACE_NOT_FOUND("ANA-404-003", HttpStatus.NOT_FOUND, "내 공간을 찾을 수 없습니다"),
    MY_SPACE_TAKEN("ANA-409-001", HttpStatus.CONFLICT, "같은 공간이 이미 내 공간에 있습니다"),

    MEMBER_NOT_FOUND("MEM-404-001", HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다"),
    MEMBER_WITHDRAWN("MEM-410-001", HttpStatus.GONE, "탈퇴한 회원입니다"),
    MEMBER_CANNOT_FOLLOW_SELF("MEM-400-001", HttpStatus.BAD_REQUEST, "자기 자신은 팔로우할 수 없습니다"),
    MEMBER_EMAIL_IN_USE("MEM-409-001", HttpStatus.CONFLICT, "이미 가입된 이메일입니다"),
    MEMBER_NICKNAME_TAKEN("MEM-409-005", HttpStatus.CONFLICT, "이미 쓰고 있는 닉네임입니다"),
    MEMBER_IDENTITY_IN_USE("MEM-409-002", HttpStatus.CONFLICT, "이미 다른 계정에 연결된 로그인입니다"),
    MEMBER_ALREADY_LINKED("MEM-409-003", HttpStatus.CONFLICT, "이미 연결된 로그인 방법입니다"),
    MEMBER_LAST_LOGIN_METHOD("MEM-409-004", HttpStatus.CONFLICT, "로그인 방법이 하나는 남아 있어야 합니다"),
    MEMBER_NOT_LINKED("MEM-404-002", HttpStatus.NOT_FOUND, "연결되지 않은 로그인 방법입니다"),

    AUTH_INVALID_TOKEN("AUTH-401-001", HttpStatus.UNAUTHORIZED, "로그인 정보를 확인할 수 없습니다"),
    AUTH_PROVIDER_DISABLED("AUTH-404-001", HttpStatus.NOT_FOUND, "지금은 쓸 수 없는 로그인 방법입니다"),
    AUTH_BAD_CREDENTIALS("AUTH-401-002", HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 맞지 않습니다"),
    AUTH_LOCKED("AUTH-423-001", HttpStatus.LOCKED, "로그인을 여러 번 실패해 잠시 막혔습니다"),
    AUTH_VERIFICATION_FAILED("AUTH-400-002", HttpStatus.BAD_REQUEST, "인증 코드가 맞지 않거나 만료되었습니다"),
    AUTH_TOO_FREQUENT("AUTH-429-001", HttpStatus.TOO_MANY_REQUESTS, "인증 메일을 너무 자주 요청했습니다"),
    AUTH_MAIL_FAILED("AUTH-503-001", HttpStatus.SERVICE_UNAVAILABLE, "인증 메일을 보내지 못했습니다. 잠시 후 다시 시도해 주세요"),
    AUTH_REDIRECT_NOT_ALLOWED("AUTH-400-001", HttpStatus.BAD_REQUEST, "허용되지 않은 돌아올 주소입니다"),

    CART_ITEM_NOT_FOUND("SHP-404-001", HttpStatus.NOT_FOUND, "장바구니에 없는 상품입니다"),
    SHOPPING_PRODUCT_NOT_FOUND("SHP-404-002", HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다"),
    REVIEW_NOT_FOUND("SHP-404-003", HttpStatus.NOT_FOUND, "쓴 리뷰가 없습니다"),
    ORDER_NOT_FOUND("SHP-404-004", HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다"),
    ASSISTANT_UNAVAILABLE("AST-503-001", HttpStatus.SERVICE_UNAVAILABLE, "쇼핑 도우미가 아직 켜져 있지 않아요"),
    ASSISTANT_FAILED("AST-502-001", HttpStatus.BAD_GATEWAY, "도우미가 답하지 못했어요"),
    LOOK_NOT_FOUND("CUR-404-001", HttpStatus.NOT_FOUND, "꾸민 방을 찾을 수 없어요"),
    CONVERSATION_NOT_FOUND("AST-404-001", HttpStatus.NOT_FOUND, "대화를 찾을 수 없어요"),
    EMPTY_ORDER("SHP-400-001", HttpStatus.BAD_REQUEST, "주문할 상품이 없습니다"),
    ORDER_NOT_CANCELLABLE("SHP-409-001", HttpStatus.CONFLICT, "배송이 시작된 주문은 취소할 수 없어요"),
    NOTHING_TO_PAY("SHP-400-002", HttpStatus.BAD_REQUEST, "결제할 금액이 없어요"),
    PAYMENT_AMOUNT_MISMATCH("SHP-400-003", HttpStatus.BAD_REQUEST, "결제 금액이 주문 금액과 달라요"),
    ORDER_NOT_AWAITING_PAYMENT("SHP-409-002", HttpStatus.CONFLICT, "결제를 기다리는 주문이 아닙니다"),
    PAYMENT_REJECTED("SHP-402-001", HttpStatus.PAYMENT_REQUIRED, "결제가 승인되지 않았어요"),
    PAYMENT_UNAVAILABLE("SHP-503-001", HttpStatus.SERVICE_UNAVAILABLE, "결제가 아직 준비되지 않았어요"),
    REVIEW_NOT_PURCHASED("SHP-403-001", HttpStatus.FORBIDDEN, "구매한 상품만 리뷰를 쓸 수 있어요"),

    BOARD_NOT_FOUND("BRD-404-001", HttpStatus.NOT_FOUND, "보드를 찾을 수 없습니다"),
    BOARD_PRODUCT_NOT_FOUND("BRD-404-002", HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다"),
    BOARD_NOT_OWNER("BRD-403-001", HttpStatus.FORBIDDEN, "내 보드만 바꿀 수 있습니다"),
    BOARD_PHOTO_NOT_FOUND("BRD-404-003", HttpStatus.NOT_FOUND, "사진을 찾을 수 없습니다"),
    BOARD_PHOTO_NOT_ALLOWED("BRD-400-001", HttpStatus.BAD_REQUEST, "사진은 스타일 보드에만 올릴 수 있습니다"),
    BOARD_PHOTO_NOT_ANALYZED("BRD-409-001", HttpStatus.CONFLICT, "사진 분석이 아직 끝나지 않았습니다"),
    BOARD_PIECE_NOT_FOUND("BRD-404-004", HttpStatus.NOT_FOUND, "사진 속 가구를 찾을 수 없습니다"),
}
