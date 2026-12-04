package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.domain.PersonalRanking
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ScoreBreakdown

/**
 * 추천 서비스들이 함께 쓰는 "회원 취향으로 순서 다듬기" 단계.
 * 로그인하지 않았거나, 저장한 상품이 없거나, 모델 파일이 없으면 아무것도 바꾸지 않는다.
 */
internal class TasteReorder(
    private val likes: MemberLikesPort,
    private val taste: PersonalTastePort,
) {
    /** 이 회원에게 취향을 적용할 준비 (추천 한 번에 저장 목록을 한 번만 읽는다) */
    fun forMember(memberId: String?): Session {
        if (memberId == null || !taste.isEnabled()) return Session(emptyList())
        return Session(likes.recentlyLiked(memberId, LIKED_LIMIT))
    }

    inner class Session(private val liked: List<ProductId>) {
        private val appliedModels = sortedSetOf<String>()

        fun apply(ranked: List<Pair<Product, ScoreBreakdown>>): List<Pair<Product, ScoreBreakdown>> {
            if (liked.isEmpty()) return ranked
            val window = ranked.take(PersonalRanking.WINDOW).map { it.first.id }
            val result = taste.tasteScores(liked, window)
            if (result.isEmpty()) return ranked
            appliedModels += result.modelVersions
            return PersonalRanking.reorder(ranked, result.scores)
        }

        /** 규칙 버전 + (적용했으면) 취향 모델 버전들. 행동 기록에 남아 버전별 성과를 나눠 볼 수 있다 */
        fun versionOf(rulesVersion: String): String =
            if (appliedModels.isEmpty()) rulesVersion else "$rulesVersion+taste-${appliedModels.joinToString(",")}"
    }

    companion object {
        /** 최근 취향을 보려고 최근에 저장한 상품만 쓴다 */
        const val LIKED_LIMIT = 20
    }
}
