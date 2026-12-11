package com.swacademy.interior.recommendation.application.service

import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ReviewerAccountRepository
import com.swacademy.interior.recommendation.domain.PersonalRanking
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ScoreBreakdown

/**
 * 추천 서비스들이 함께 쓰는 "회원 취향으로 순서 다듬기" 단계.
 * 취향은 MemberTaste 가 정한다: 학습 모델에 있는 회원(시연 회원)은 학습된 사용자 벡터, 아니면 담은 상품.
 * 로그인하지 않았거나, 취향 출처가 없거나, 모델 파일이 없으면 아무것도 바꾸지 않는다.
 */
internal class TasteReorder(
    likes: MemberLikesPort,
    taste: PersonalTastePort,
    accounts: ReviewerAccountRepository? = null,
) {
    private val memberTaste = MemberTaste(likes, taste, accounts)

    /** 이 회원에게 취향을 적용할 준비 (추천 한 번에 취향 출처를 한 번만 읽는다) */
    fun forMember(memberId: String?): Session = Session(memberTaste.of(memberId))

    inner class Session(private val source: MemberTaste.Source) {
        private val appliedModels = sortedSetOf<String>()

        fun apply(ranked: List<Pair<Product, ScoreBreakdown>>): List<Pair<Product, ScoreBreakdown>> {
            if (source.isEmpty()) return ranked
            val window = ranked.take(PersonalRanking.WINDOW).map { it.first.id }
            val result = source.scores(window)
            if (result.isEmpty()) return ranked
            appliedModels += result.modelVersions
            return PersonalRanking.reorder(ranked, result.scores)
        }

        /** 규칙 버전 + (적용했으면) 취향 모델 버전들. 행동 기록에 남아 버전별 성과를 나눠 볼 수 있다 */
        fun versionOf(rulesVersion: String): String =
            if (appliedModels.isEmpty()) rulesVersion else "$rulesVersion+taste-${appliedModels.joinToString(",")}"
    }
}
