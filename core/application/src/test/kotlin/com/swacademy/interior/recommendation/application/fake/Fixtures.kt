package com.swacademy.interior.recommendation.application.fake

import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.Color
import com.swacademy.interior.recommendation.domain.Price
import com.swacademy.interior.recommendation.domain.PriceTier
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductAttributes
import com.swacademy.interior.recommendation.domain.ProductId

val TABLES = Category("Tables")
val CHAIRS = Category("Chairs")

val brown = Color("Brown")
val black = Color("Black")
val white = Color("White")

fun product(
    id: String,
    category: Category,
    styles: Set<String> = setOf("Traditional"),
    colors: Set<Color> = emptySet(),
    reviewCount: Int = 1,
    brand: String? = null,
    scope: String? = null,
    priceTier: PriceTier? = null,
    audience: Audience = Audience.ADULT,
    priceKrw: Int? = null,
    materials: Set<String> = setOf("Wood"),
    name: String = "product-$id",
) = Product(
    id = ProductId(id),
    name = name,
    category = category,
    attributes = ProductAttributes(styles = styles, colors = colors, materials = materials, brand = brand, priceTier = priceTier),
    reviewCount = reviewCount,
    scope = scope,
    audience = audience,
    price = priceKrw?.let { Price(it) },
)
