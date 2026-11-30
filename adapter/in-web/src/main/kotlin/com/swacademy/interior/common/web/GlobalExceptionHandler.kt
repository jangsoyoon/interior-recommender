package com.swacademy.interior.common.web

import com.swacademy.interior.recommendation.domain.RecommendationException
import org.slf4j.LoggerFactory
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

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
    }

    @ExceptionHandler(MethodArgumentNotValidException::class, IllegalArgumentException::class)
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
