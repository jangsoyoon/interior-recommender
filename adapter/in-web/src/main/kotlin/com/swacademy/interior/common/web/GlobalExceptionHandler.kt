package com.swacademy.interior.common.web

import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.member.adapter.`in`.web.AppLoginException
import com.swacademy.interior.member.application.port.out.MailDeliveryFailed
import com.swacademy.interior.member.domain.MemberException
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.shopping.domain.CartException
import com.swacademy.interior.shopping.domain.OrderException
import com.swacademy.interior.assistant.application.port.`in`.AssistantException
import com.swacademy.interior.curation.application.port.`in`.CurationException
import com.swacademy.interior.assistant.application.port.`in`.ConversationNotFound
import com.swacademy.interior.shopping.domain.ReviewException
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
        is RecommendationException.ReviewerNotFound -> problem(ErrorCode.REVIEWER_NOT_FOUND, e.message)
    }

    @ExceptionHandler(RoomAnalysisException::class)
    fun handleRoomAnalysis(e: RoomAnalysisException): ProblemDetail = when (e) {
        is RoomAnalysisException.NotFound -> problem(ErrorCode.ANALYSIS_NOT_FOUND, e.message)
        is RoomAnalysisException.InvalidPhoto -> problem(ErrorCode.INVALID_PHOTO, e.message)
        is RoomAnalysisException.PhotoNotFound -> problem(ErrorCode.ANALYSIS_PHOTO_NOT_FOUND, e.message)
        is RoomAnalysisException.SpaceNotFound -> problem(ErrorCode.MY_SPACE_NOT_FOUND, e.message)
        is RoomAnalysisException.SpaceTaken -> problem(ErrorCode.MY_SPACE_TAKEN, e.message)
    }

    @ExceptionHandler(MemberException::class)
    fun handleMember(e: MemberException): ProblemDetail = when (e) {
        is MemberException.NotFound -> problem(ErrorCode.MEMBER_NOT_FOUND, e.message)
        is MemberException.Withdrawn -> problem(ErrorCode.MEMBER_WITHDRAWN, e.message)
        is MemberException.CannotFollowSelf -> problem(ErrorCode.MEMBER_CANNOT_FOLLOW_SELF, e.message)
        is MemberException.EmailAlreadyUsed -> problem(ErrorCode.MEMBER_EMAIL_IN_USE, e.message)
        is MemberException.NicknameTaken -> problem(ErrorCode.MEMBER_NICKNAME_TAKEN, e.message)
        is MemberException.InvalidCredentials -> problem(ErrorCode.AUTH_BAD_CREDENTIALS, e.message)
        is MemberException.AccountLocked -> problem(ErrorCode.AUTH_LOCKED, e.message)
        is MemberException.VerificationFailed -> problem(ErrorCode.AUTH_VERIFICATION_FAILED, e.message)
        is MemberException.VerificationTooFrequent -> problem(ErrorCode.AUTH_TOO_FREQUENT, e.message)
        // 화면이 "○○님 계정에서 옮길까요?"를 물을 수 있게 그 회원 닉네임과 옮긴 뒤 그 계정이 남는지를 같이 준다
        is MemberException.IdentityInUse -> problem(ErrorCode.MEMBER_IDENTITY_IN_USE, e.message).apply {
            setProperty("otherNickname", e.otherNickname)
            setProperty("otherKeepsAccount", e.otherKeepsAccount)
        }
        is MemberException.AlreadyLinked -> problem(ErrorCode.MEMBER_ALREADY_LINKED, e.message)
        is MemberException.LastLoginMethod -> problem(ErrorCode.MEMBER_LAST_LOGIN_METHOD, e.message)
        is MemberException.NotLinked -> problem(ErrorCode.MEMBER_NOT_LINKED, e.message)
    }

    @ExceptionHandler(AppLoginException::class)
    fun handleAppLogin(e: AppLoginException): ProblemDetail = when (e) {
        is AppLoginException.InvalidToken -> problem(ErrorCode.AUTH_INVALID_TOKEN, null)  // 제공자 응답 내용은 내려보내지 않는다
        is AppLoginException.ProviderDisabled -> problem(ErrorCode.AUTH_PROVIDER_DISABLED, e.message)
        is AppLoginException.RedirectNotAllowed -> problem(ErrorCode.AUTH_REDIRECT_NOT_ALLOWED, e.message)
    }

    @ExceptionHandler(AssistantException::class)
    fun handleAssistant(e: AssistantException): ProblemDetail = when (e) {
        is AssistantException.Unavailable -> problem(ErrorCode.ASSISTANT_UNAVAILABLE, e.message)
        is AssistantException.Failed -> problem(ErrorCode.ASSISTANT_FAILED, e.message)
    }

    @ExceptionHandler(ConversationNotFound::class)
    fun handleConversation(e: ConversationNotFound): ProblemDetail = problem(ErrorCode.CONVERSATION_NOT_FOUND, e.message)

    @ExceptionHandler(CurationException::class)
    fun handleCuration(e: CurationException): ProblemDetail = when (e) {
        is CurationException.NotFound -> problem(ErrorCode.LOOK_NOT_FOUND, e.message)
    }

    @ExceptionHandler(OrderException::class)
    fun handleOrder(e: OrderException): ProblemDetail = when (e) {
        is OrderException.EmptyOrder -> problem(ErrorCode.EMPTY_ORDER, e.message)
        is OrderException.OrderNotFound -> problem(ErrorCode.ORDER_NOT_FOUND, e.message)
        is OrderException.NotCancellable -> problem(ErrorCode.ORDER_NOT_CANCELLABLE, e.message)
        is OrderException.NothingToPay -> problem(ErrorCode.NOTHING_TO_PAY, e.message)
        is OrderException.AmountMismatch -> problem(ErrorCode.PAYMENT_AMOUNT_MISMATCH, e.message)
        is OrderException.NotAwaitingPayment -> problem(ErrorCode.ORDER_NOT_AWAITING_PAYMENT, e.message)
        // 토스가 준 문구(사용자용)를 그대로 보여 주고, 토스 에러 코드도 함께 준다
        is OrderException.PaymentRejected -> problem(ErrorCode.PAYMENT_REJECTED, e.message).apply { setProperty("paymentCode", e.code) }
        is OrderException.PaymentUnavailable -> problem(ErrorCode.PAYMENT_UNAVAILABLE, e.message)
    }

    @ExceptionHandler(ReviewException::class)
    fun handleReview(e: ReviewException): ProblemDetail = when (e) {
        is ReviewException.NotPurchased -> problem(ErrorCode.REVIEW_NOT_PURCHASED, e.message)
        is ReviewException.ReviewNotFound -> problem(ErrorCode.REVIEW_NOT_FOUND, e.message)
    }

    @ExceptionHandler(CartException::class)
    fun handleCart(e: CartException): ProblemDetail = when (e) {
        is CartException.ItemNotInCart -> problem(ErrorCode.CART_ITEM_NOT_FOUND, e.message)
        is CartException.ProductNotFound -> problem(ErrorCode.SHOPPING_PRODUCT_NOT_FOUND, e.message)
    }

    @ExceptionHandler(BoardException::class)
    fun handleBoard(e: BoardException): ProblemDetail = when (e) {
        is BoardException.NotFound -> problem(ErrorCode.BOARD_NOT_FOUND, e.message)
        is BoardException.NotOwner -> problem(ErrorCode.BOARD_NOT_OWNER, e.message)
        is BoardException.ProductNotFound -> problem(ErrorCode.BOARD_PRODUCT_NOT_FOUND, e.message)
        is BoardException.PhotoNotFound -> problem(ErrorCode.BOARD_PHOTO_NOT_FOUND, e.message)
        is BoardException.MemberNotFound -> problem(ErrorCode.BOARD_NOT_FOUND, e.message)
        is BoardException.PhotoNotAllowed -> problem(ErrorCode.BOARD_PHOTO_NOT_ALLOWED, e.message)
        is BoardException.PhotoNotAnalyzed -> problem(ErrorCode.BOARD_PHOTO_NOT_ANALYZED, e.message)
        is BoardException.PieceNotFound -> problem(ErrorCode.BOARD_PIECE_NOT_FOUND, e.message)
    }

    /** 메일 서버 문제. 원인(계정·연결)은 메일 어댑터가 로그에 남겼다 */
    @ExceptionHandler(MailDeliveryFailed::class)
    fun handleMail(e: MailDeliveryFailed): ProblemDetail = problem(ErrorCode.AUTH_MAIL_FAILED, null)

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
