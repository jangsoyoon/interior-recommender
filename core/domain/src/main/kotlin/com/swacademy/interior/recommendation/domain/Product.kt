package com.swacademy.interior.recommendation.domain

@JvmInline
value class ProductId(val value: String)

@JvmInline
value class Category(val name: String)

/**
 * 추천 대상 상품.
 * 2단계에서 JPA 엔티티와 통합한다 (jakarta.persistence 어노테이션만 메타데이터로 추가).
 */
class Product(
    val id: ProductId,
    val name: String,
    val category: Category,
    val attributes: ProductAttributes,
    val reviewCount: Int,
) {
    fun belongsTo(category: Category): Boolean = this.category == category

    override fun equals(other: Any?): Boolean = other is Product && other.id == id
    override fun hashCode(): Int = id.hashCode()
}
