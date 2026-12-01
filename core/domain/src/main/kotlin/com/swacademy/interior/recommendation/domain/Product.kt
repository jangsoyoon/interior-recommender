package com.swacademy.interior.recommendation.domain

@JvmInline
value class ProductId(val value: String)

@JvmInline
value class Category(val name: String)

/**
 * 추천 대상 상품.
 * 카탈로그는 파이썬 파이프라인 결과를 적재해서 읽기만 하므로 JDBC로 매핑한다.
 */
class Product(
    val id: ProductId,
    val name: String,
    val category: Category,
    val attributes: ProductAttributes,
    val reviewCount: Int,
    val imageUrl: String? = null,
    /** 품목 묶음 (dining_furniture, table_linens, bedding ...). 공간을 얼마나 반영할지 정하는 데 쓴다 */
    val scope: String? = null,
) {
    fun belongsTo(category: Category): Boolean = this.category == category

    /** 이름에 검색어가 들어 있는지 (대소문자 무시) */
    fun matchesKeyword(keyword: String): Boolean = name.contains(keyword, ignoreCase = true)

    override fun equals(other: Any?): Boolean = other is Product && other.id == id
    override fun hashCode(): Int = id.hashCode()
}
