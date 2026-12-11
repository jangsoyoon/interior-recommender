package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ReviewerAccountRepository
import com.swacademy.interior.recommendation.application.port.out.TasteScores
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ReviewerKey

/**
 * 회원 취향 점수를 한곳에서 매긴다 (방 추천 순서 다듬기, 상품 목록 추천순이 같이 쓴다).
 *  1. 학습 모델에 있는 사람(시연 회원: 리뷰어 연결)이면 그 사람의 학습된 사용자 벡터 — 그동안의 구매·리뷰 전부가 담긴 취향
 *  2. 아니면 우리 서비스에서 북마크·장바구니에 담은 상품 벡터의 평균
 *  3. 둘 다 없으면 점수 없음 (부르는 쪽이 순서를 그대로 둔다)
 * 1이 있어도 2가 1이 없는 모델(예: 다이닝 리뷰어가 담은 방 상품)을 덮도록 합친다
 */
internal class MemberTaste(
    private val likes: MemberLikesPort,
    private val taste: PersonalTastePort,
    private val accounts: ReviewerAccountRepository?,
) {
    fun isEnabled(): Boolean = taste.isEnabled()

    /** 이 회원의 취향 출처 (한 번 읽어 두고 여러 번 매긴다) */
    fun of(memberId: String?): Source {
        if (memberId == null || !taste.isEnabled()) return Source(null, emptyList())
        val learned = accounts?.findByMemberId(memberId)?.reviewer
        return Source(learned, likes.recentlyLiked(memberId, LIKED_LIMIT))
    }

    inner class Source(
        private val learned: ReviewerKey?,
        private val liked: List<ProductId>,
    ) {
        fun isEmpty(): Boolean = learned == null && liked.isEmpty()

        fun scores(candidateIds: List<ProductId>): TasteScores {
            if (isEmpty() || candidateIds.isEmpty()) return TasteScores.NONE
            val fromUser = learned?.let { taste.userScores(it.model, it.reviewerId, candidateIds) } ?: TasteScores.NONE
            val rest = candidateIds.filter { it !in fromUser.scores }
            val fromLikes = if (liked.isEmpty() || rest.isEmpty()) TasteScores.NONE else taste.tasteScores(liked, rest)
            if (fromLikes.isEmpty()) return fromUser
            if (fromUser.isEmpty()) return fromLikes
            return TasteScores(fromUser.scores + fromLikes.scores, fromUser.modelVersions + fromLikes.modelVersions)
        }
    }

    companion object {
        /** 최근 취향을 보려고 최근에 담은 상품만 쓴다 */
        const val LIKED_LIMIT = 20
    }
}
