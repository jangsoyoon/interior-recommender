package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.Category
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
    /** categories 가 비어 있으면 모든 품목 */
    fun searchByKeyword(keyword: String?, categories: Collection<Category>, limit: Int, offset: Int = 0): List<Product>
}
