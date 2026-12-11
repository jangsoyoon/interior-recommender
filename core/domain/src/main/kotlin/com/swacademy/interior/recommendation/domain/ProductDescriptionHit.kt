package com.swacademy.interior.recommendation.domain

/**
 * 설명 글 검색 결과 하나: 상품과, 질문 낱말이 나온 둘레의 짧은 글.
 * reviewSnippet 은 실제 구매자 리뷰에서 그 낱말이 나온 문장 (리뷰에서도 찾았을 때만)
 */
data class ProductDescriptionHit(
    val productId: ProductId,
    val snippet: String,
    val rank: Double,
    val reviewSnippet: String? = null,
)
