package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.ProductId

/**
 * 학습 모델(SPiKE)로 매긴 회원 취향 점수.
 * 팀원이 내보낸 export 폴더(item_emb.f32 + item_ids.txt + manifest.json)를 어댑터가 읽는다.
 * 모델은 여러 개일 수 있다 (다이닝, 방 꾸미기를 따로 학습). 폴더가 없으면 꺼진 상태 → 추천은 지금과 똑같이 동작한다.
 *
 * 상품 벡터끼리의 가까움은 쓰지 않는다. 팀원 보고서: 가까운 상품 10개 중 81%가 같은 품목이라
 * "식탁에 어울리는 의자"처럼 품목을 건너는 용도에는 약하고, 학습도 "사용자 · 상품" 점수로만 했다.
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
}

/** 후보별 취향 점수와, 점수를 매긴 모델 버전 (응답·행동 기록에 남긴다) */
class TasteScores(
    val scores: Map<ProductId, Double>,
    val modelVersions: Set<String>,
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
