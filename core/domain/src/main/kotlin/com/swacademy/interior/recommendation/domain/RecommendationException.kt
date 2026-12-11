package com.swacademy.interior.recommendation.domain

/** 추천 도메인의 예외. 웹 어댑터가 종류별로 HTTP 응답(ProblemDetail)으로 바꾼다. */
sealed class RecommendationException(message: String) : RuntimeException(message) {
    class ProductNotFound(val productId: ProductId) :
        RecommendationException("상품을 찾을 수 없습니다: ${productId.value}")

    class NoComplementCategory(val category: Category) :
        RecommendationException("함께 추천할 품목이 정의되지 않았습니다: ${category.name}")

    /** 공간만 보고 추천하려는데 공간 분석이 아직 끝나지 않음 */
    class RoomNotReady(val analysisId: String) :
        RecommendationException("공간 분석이 아직 끝나지 않았습니다: $analysisId")

    /** 이 품목에 추천할 수 있는 상품이 카탈로그에 없음 (한 세트의 중심 가구를 고를 수 없을 때) */
    class NoCandidates(val category: Category) :
        RecommendationException("추천할 상품이 없습니다: ${category.name}")

    /** 리뷰어로 체험하기: 학습 데이터에 없는 리뷰어 (또는 체험 데이터가 꺼져 있음) */
    class ReviewerNotFound(val reviewerId: String) :
        RecommendationException("리뷰어를 찾을 수 없습니다: $reviewerId")
}
