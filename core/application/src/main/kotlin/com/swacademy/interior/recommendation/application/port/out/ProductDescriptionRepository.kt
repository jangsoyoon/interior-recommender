package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductDescriptionHit
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.data.repository.Repository

/** 상품 설명 글 (JDBC + PostgreSQL 영어 전문 검색) */
interface ProductDescriptionRepository : Repository<ProductDescriptionHit, ProductId> {
    fun findBody(id: ProductId): String?

    /** 상품마다 골라 둔 리뷰 문장 (★별점 "문장" | …). 없으면 null */
    fun findReviews(id: ProductId): String?

    /**
     * 설명 글에서 query(영어 낱말)를 찾는다. 추천 후보 상품만, 관련도 순.
     * categories 가 비어 있으면 모든 품목. snippet 은 찾은 낱말 둘레의 짧은 글, reviewSnippet 은 리뷰에서 찾은 문장
     */
    fun search(query: String, categories: Set<Category>, limit: Int): List<ProductDescriptionHit>
}
