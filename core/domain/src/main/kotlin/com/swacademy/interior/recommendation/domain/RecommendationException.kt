package com.swacademy.interior.recommendation.domain

/** 추천 도메인의 예외. 웹 어댑터가 종류별로 HTTP 응답(ProblemDetail)으로 바꾼다. */
sealed class RecommendationException(message: String) : RuntimeException(message) {
    class ProductNotFound(val productId: ProductId) :
        RecommendationException("상품을 찾을 수 없습니다: ${productId.value}")

    class NoComplementCategory(val category: Category) :
        RecommendationException("함께 추천할 품목이 정의되지 않았습니다: ${category.name}")
}
