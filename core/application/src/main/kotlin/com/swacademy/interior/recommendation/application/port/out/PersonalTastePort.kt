package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.PairModelKind
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ReviewerModel

/**
 * 학습 모델(SPiKE)로 매긴 회원 취향 점수.
 * 팀원이 내보낸 export 폴더(item_emb.f32 + item_ids.txt + manifest.json)를 어댑터가 읽는다.
 * 모델은 여러 개일 수 있다 (다이닝, 방 꾸미기를 따로 학습). 폴더가 없으면 꺼진 상태 → 추천은 지금과 똑같이 동작한다.
 *
 * 상품 벡터끼리의 가까움(pairScores)은 기준 상품이 있는 다이닝 추천에서만 쓴다.
 * 팀원 보고서로는 가까운 상품 10개 중 81%가 같은 품목이라 품목을 건너는 데 약해 보였지만,
 * 후보 품목 안에서 0~1로 다시 펴서 쓰면 다이닝 상품 → 상품 평가에서 +0.036 (식탁 → 의자 0.83 → 0.93) 이었다.
 * 방 꾸미기에서는 효과가 없어 쓰지 않는다 (어디에 쓸지는 ScoringStrategy 가 정한다).
 */
interface PersonalTastePort {
    /** 적재된 모델이 하나라도 있는지 */
    fun isEnabled(): Boolean

    /**
     * 모델마다: 회원이 좋아한(저장한) 상품 중 그 모델에 있는 것으로 회원 벡터를 만들고(평균),
     * 그 모델에 있는 후보마다 "회원 벡터 · 상품 벡터"를 매긴다.
     * 다른 모델의 벡터는 서로 비교할 수 없어서 섞지 않는다 (다이닝에서 저장한 그릇은 침대 순서에 영향 없음)
     */
    fun tasteScores(likedIds: List<ProductId>, candidateIds: List<ProductId>): TasteScores

    /**
     * 기준 상품과 후보의 코사인 (길이를 1로 맞춘 상품 벡터끼리). 기준 상품이 있는 모델 안의 후보만 매긴다.
     * 기준 상품이 어느 모델에도 없으면 NONE.
     */
    fun pairScores(anchorId: ProductId, candidateIds: List<ProductId>): TasteScores

    /**
     * 학습 모델에 있는 사용자(시연 회원의 리뷰어)의 사용자 벡터로 후보를 매긴다: "사용자 벡터 · 상품 벡터".
     * 그 사용자가 있는 모델의 상품만 점수가 나온다 (다른 모델 상품은 빠진다). 없으면 NONE
     */
    fun userScores(model: ReviewerModel, userId: String, candidateIds: List<ProductId>): TasteScores = TasteScores.NONE
}

/**
 * 후보별 취향 점수와, 점수를 매긴 모델 버전 (응답·행동 기록에 남긴다)
 * @param pairKind pairScores 일 때 어떤 벡터로 매겼는지 (학습 벡터 / 사진 글 투영). 어울림 비중이 다르다
 */
class TasteScores(
    val scores: Map<ProductId, Double>,
    val modelVersions: Set<String>,
    val pairKind: PairModelKind = PairModelKind.LEARNED,
) {
    fun isEmpty(): Boolean = scores.isEmpty()

    companion object {
        val NONE = TasteScores(emptyMap(), emptySet())
    }
}

/** 회원이 좋아한 상품 (지금은 보드에 저장한 상품, 최근에 저장한 순) */
fun interface MemberLikesPort {
    fun recentlyLiked(memberId: String, limit: Int): List<ProductId>
}
