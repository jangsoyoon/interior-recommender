package com.swacademy.interior.recommendation.domain

import java.time.Instant

/**
 * 학습 데이터의 아마존 리뷰어 (Amazon Reviews 2023 의 익명화된 ID). "리뷰어로 체험하기"에서 쓴다:
 * 이 사람이 그동안 리뷰한 상품을 보여 주고, 팀원 SPiKE 모델이 이 사람의 사용자 벡터로 무엇을 추천하는지 보여 준다.
 * 이름·닉네임은 없다.
 */
enum class ReviewerModel {
    DINING, ROOM;

    companion object {
        fun of(value: String?): ReviewerModel? = entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
    }
}

class ReviewerSummary(
    val id: String,
    val model: ReviewerModel,
    val reviewCount: Int,
    val firstReviewedAt: Instant,
    val lastReviewedAt: Instant,
)

/** 리뷰 하나 (제목만. 본문은 서비스에 두지 않는다) */
class Review(
    val itemId: ProductId,
    val rating: Double?,
    val title: String,
    val reviewedAt: Instant,
)

/** 리뷰어 한 명을 가리키는 키 (같은 사람이 다이닝·방 양쪽에 있을 수 있어서 모델과 함께) */
data class ReviewerKey(val model: ReviewerModel, val reviewerId: String) {
    init {
        require(reviewerId.isNotBlank() && reviewerId.length <= MAX_ID) { "리뷰어 ID가 올바르지 않습니다" }
    }

    companion object {
        const val MAX_ID = 64
    }
}

/**
 * 회원 ↔ 학습 모델의 사용자. 모델은 회원을 모르고 자기 사용자 ID(user_ids.txt)로만 벡터를 갖고 있어서,
 * 이 연결이 있으면 그 회원에게 그 사용자 벡터로 추천한다.
 * 지금은 시연 회원(학습 데이터 리뷰어 한 명 = 회원 한 명)만 연결한다.
 * 행동 기록으로 다시 학습하면 회원의 가명 키가 곧 사용자 ID 가 되어 같은 자리에 들어간다.
 * 한 회원에 한 사용자, 한 사용자에 한 회원.
 */
class ReviewerAccount private constructor(
    val memberId: String,
    val reviewer: ReviewerKey,
    val linkedAt: Instant,
) {
    fun isSameReviewer(other: ReviewerKey): Boolean = reviewer == other

    companion object {
        fun link(memberId: String, reviewer: ReviewerKey, at: Instant = Instant.now()): ReviewerAccount {
            require(memberId.isNotBlank()) { "회원 번호가 비어 있습니다" }
            return ReviewerAccount(memberId, reviewer, at)
        }

        /** 저장소에서 읽을 때 */
        fun restore(memberId: String, reviewer: ReviewerKey, linkedAt: Instant) = ReviewerAccount(memberId, reviewer, linkedAt)
    }
}
