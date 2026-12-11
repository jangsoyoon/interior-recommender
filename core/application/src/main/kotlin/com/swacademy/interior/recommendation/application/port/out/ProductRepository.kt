package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.PriceRange
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.data.repository.Repository

/**
 * 상품 카탈로그. Spring Data의 Repository 마커만 확장해서 Fake 구현 부담을 줄인다.
 * (CrudRepository/JpaRepository는 쓰지 않는다)
 */
interface ProductRepository : Repository<Product, ProductId> {
    fun findById(id: ProductId): Product?

    /** 여러 상품을 한 번에 (보드에 담은 상품 보여 주기). 없는 번호는 결과에서 빠지고, 순서는 보장하지 않는다 */
    fun findAllByIds(ids: Collection<ProductId>): List<Product>

    /** 품질 필터(평점·리뷰 수, 시즌·업소용 제외)를 통과한 후보만 */
    fun findRecommendableByCategory(category: Category): List<Product>

    /**
     * 상품 검색 (기준 상품 고르기용). 검색어는 이름 기준, 카테고리는 선택.
     * 품질 필터를 통과한 상품을 먼저, 그 안에서 리뷰 많은 순으로 돌려준다
     */
    /** 인기 순. offset 개를 건너뛰고 limit 개 (상품 목록 화면의 "더 보기") */
    /**
     * categories 가 비어 있으면 모든 품목. price 로 가격대를 거르고, order 로 정렬한다
     * (RECOMMENDED 는 저장소가 모르므로 POPULAR 로 본다: 서비스가 그 위에서 취향으로 다시 정렬한다)
     */
    fun searchByKeyword(
        keyword: String?,
        categories: Collection<Category>,
        limit: Int,
        offset: Int = 0,
        price: PriceRange = PriceRange.ANY,
        order: CatalogSort = CatalogSort.POPULAR,
        /** 이 브랜드만 (대소문자 무시, 정확히 같은 이름). null 이면 모든 브랜드 */
        brand: String? = null,
        /** 스타일·마감·색상·소재 태그 하나 (대소문자 무시) */
        tag: String? = null,
    ): List<Product>

    /** searchByKeyword 와 같은 조건에 맞는 상품 수 (목록 화면의 "전체 N개") */
    fun countByKeyword(
        keyword: String?,
        categories: Collection<Category>,
        price: PriceRange = PriceRange.ANY,
        brand: String? = null,
        tag: String? = null,
    ): Long
}
