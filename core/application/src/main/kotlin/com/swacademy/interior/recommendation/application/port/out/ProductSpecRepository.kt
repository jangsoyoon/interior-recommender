package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductSpec
import org.springframework.data.repository.Repository

/** 상품 스펙 (JDBC 로 구현, 적재는 CatalogSeeder 가 product_specs.csv 로) */
interface ProductSpecRepository : Repository<ProductSpec, ProductId> {
    /** 스펙이 없는 상품은 결과에서 빠진다 */
    fun findAllByIds(ids: Collection<ProductId>): List<ProductSpec>
}
