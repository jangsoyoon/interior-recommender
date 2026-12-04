package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.ProductId

/** 미리 계산해 둔 이미지 임베딩(CLIP)으로 유사도를 구한다. */
interface ImageSimilarityPort {
    /** 기준 상품과 후보들의 원래 코사인 유사도 (정규화 전). 임베딩이 없는 후보는 결과에서 빠진다. */
    fun similarities(anchorId: ProductId, candidateIds: List<ProductId>): Map<ProductId, Double>

    /**
     * 주어진 벡터(예: 공간 사진의 CLIP 벡터)와 후보들의 코사인 유사도.
     * 벡터는 상품 임베딩과 같은 모델·차원이어야 한다. 임베딩이 없는 후보는 결과에서 빠진다.
     */
    fun similaritiesTo(vector: FloatArray, candidateIds: List<ProductId>): Map<ProductId, Double>
}
