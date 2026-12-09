package com.swacademy.interior.common.web

import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.member.adapter.`in`.web.AppLoginException
import com.swacademy.interior.member.domain.MemberException
import com.swacademy.interior.recommendation.domain.RecommendationException
import org.slf4j.LoggerFactory
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.support.MissingServletRequestPartException

/**
 * 모든 에러를 RFC 7807 ProblemDetail 형식으로 응답한다.
 * { "type", "title", "status", "detail", "instance", "code" }
 */
@RestControllerAdvice
class GlobalExceptionHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(RecommendationException::class)
    fun handleRecommendation(e: RecommendationException): ProblemDetail = when (e) {
        is RecommendationException.ProductNotFound -> problem(ErrorCode.PRODUCT_NOT_FOUND, e.message)
        is RecommendationException.NoComplementCategory -> problem(ErrorCode.NO_COMPLEMENT_CATEGORY, e.message)
        is RecommendationException.RoomNotReady -> problem(ErrorCode.ROOM_NOT_READY, e.message)
        is RecommendationException.NoCandidates -> problem(ErrorCode.NO_CANDIDATES, e.message)
    }

    @ExceptionHandler(RoomAnalysisException::class)
    fun handleRoomAnalysis(e: RoomAnalysisException): ProblemDetail = when (e) {
        is RoomAnalysisException.NotFound -> problem(ErrorCode.ANALYSIS_NOT_FOUND, e.message)
        is RoomAnalysisException.InvalidPhoto -> problem(ErrorCode.INVALID_PHOTO, e.message)
    }

    @ExceptionHandler(MemberException::class)
    fun handleMember(e: MemberException): ProblemDetail = when (e) {
        is MemberException.NotFound -> problem(ErrorCode.MEMBER_NOT_FOUND, e.message)
        is MemberException.Withdrawn -> problem(ErrorCode.MEMBER_WITHDRAWN, e.message)
        is MemberException.CannotFollowSelf -> problem(ErrorCode.MEMBER_CANNOT_FOLLOW_SELF, e.message)
    }

    @ExceptionHandler(AppLoginException::class)
    fun handleAppLogin(e: AppLoginException): ProblemDetail = when (e) {
        is AppLoginException.InvalidToken -> problem(ErrorCode.AUTH_INVALID_TOKEN, null)  // 제공자 응답 내용은 내려보내지 않는다
        is AppLoginException.ProviderDisabled -> problem(ErrorCode.AUTH_PROVIDER_DISABLED, e.message)
        is AppLoginException.RedirectNotAllowed -> problem(ErrorCode.AUTH_REDIRECT_NOT_ALLOWED, e.message)
    }

    @ExceptionHandler(BoardException::class)
    fun handleBoard(e: BoardException): ProblemDetail = when (e) {
        is BoardException.NotFound -> problem(ErrorCode.BOARD_NOT_FOUND, e.message)
        is BoardException.NotOwner -> problem(ErrorCode.BOARD_NOT_OWNER, e.message)
        is BoardException.ProductNotFound -> problem(ErrorCode.BOARD_PRODUCT_NOT_FOUND, e.message)
        is BoardException.PhotoNotFound -> problem(ErrorCode.BOARD_PHOTO_NOT_FOUND, e.message)
        is BoardException.PhotoNotAllowed -> problem(ErrorCode.BOARD_PHOTO_NOT_ALLOWED, e.message)
        is BoardException.PhotoNotAnalyzed -> problem(ErrorCode.BOARD_PHOTO_NOT_ANALYZED, e.message)
        is BoardException.PieceNotFound -> problem(ErrorCode.BOARD_PIECE_NOT_FOUND, e.message)
    }

    /** 도메인의 상태 전환 규칙 위반 (예: 이미 완료된 분석을 다시 완료) */
    @ExceptionHandler(IllegalStateException::class)
    fun handleInvalidState(e: IllegalStateException): ProblemDetail = problem(ErrorCode.INVALID_STATE, e.message)

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleTooLarge(e: MaxUploadSizeExceededException): ProblemDetail = problem(ErrorCode.PAYLOAD_TOO_LARGE, null)

    @ExceptionHandler(
        MethodArgumentNotValidException::class,
        MissingServletRequestPartException::class,
        IllegalArgumentException::class,
    )
    fun handleInvalid(e: Exception): ProblemDetail = problem(ErrorCode.INVALID_REQUEST, e.message)

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(e: Exception): ProblemDetail {
        log.error("unexpected error", e)
        return problem(ErrorCode.INTERNAL_ERROR, null)
    }

    private fun problem(code: ErrorCode, detail: String?): ProblemDetail =
        ProblemDetail.forStatusAndDetail(code.status, detail ?: code.title).apply {
            title = code.title
            setProperty("code", code.code)
        }
}
