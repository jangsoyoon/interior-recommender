package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.Category

/** 품목 연결표: 기준 품목에 함께 추천할 품목들 (식탁 → 의자, 벤치, 매트, 수저 ...) */
interface ComplementCategoryRepository {
    fun targetsOf(anchorCategory: Category): List<Category>

    /** 기준 상품으로 고를 수 있는 품목 (연결표에 기준 품목으로 등록된 것) */
    fun anchorCategories(): List<Category>
}
