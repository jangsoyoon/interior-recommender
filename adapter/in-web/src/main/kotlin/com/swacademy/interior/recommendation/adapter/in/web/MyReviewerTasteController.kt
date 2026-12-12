package com.swacademy.interior.recommendation.adapter.`in`.web

import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.application.port.`in`.ReviewerAccountUseCase
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 학습 데이터 리뷰어가 연결된 회원(시연 회원)의 첫 화면 추천과 마이페이지 리뷰.
 *  GET /api/v1/me/reviewer-taste?limit=24 → 200 { reviewer, modelVersion, history, recommendations }
 *  연결이 없으면 204 (화면은 이 칸을 그리지 않는다)
 */
@RestController
class MyReviewerTasteController(
    private val accounts: ReviewerAccountUseCase,
) {
    @GetMapping("/api/v1/me/reviewer-taste")
    fun taste(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @RequestParam(defaultValue = "24") limit: Int,
    ): ResponseEntity<ReviewerExplorationResponse> {
        require(limit in 1..60) { "limit은 1~60 사이여야 합니다" }
        val taste = accounts.tasteOf(principal.memberId, limit) ?: return ResponseEntity.noContent().build()
        return ResponseEntity.ok(taste.toResponse())
    }

    /** 마이페이지 구매 기록·내 리뷰 (최근 순). 연결된 리뷰어가 없으면 빈 목록 */
    @GetMapping("/api/v1/me/reviews")
    fun reviews(@AuthenticationPrincipal principal: MemberPrincipal): List<ReviewedProductResponse> =
        accounts.reviewsOf(principal.memberId).map {
            ReviewedProductResponse(it.product.toSummary(), it.review.rating, it.review.title, it.review.reviewedAt, it.body, it.hidden)
        }
}
