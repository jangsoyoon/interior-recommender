package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.PriceRange
import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.Color
import com.swacademy.interior.recommendation.domain.Price
import com.swacademy.interior.recommendation.domain.PriceTier
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductAttributes
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.simple.JdbcClient
import java.sql.ResultSet

@org.springframework.stereotype.Repository
class JdbcProductRepository(
    private val jdbc: JdbcClient,
) : ProductRepository {

    override fun findById(id: ProductId): Product? =
        jdbc.sql("select * from product where item_id = :id")
            .param("id", id.value)
            .query(PRODUCT_MAPPER)
            .optional()
            .orElse(null)

    /** 보드에 담은 상품처럼 추천 후보에서 빠진 상품도 보여 줘야 해서 recommendable 조건을 두지 않는다 */
    override fun findAllByIds(ids: Collection<ProductId>): List<Product> {
        if (ids.isEmpty()) return emptyList()
        return jdbc.sql("select * from product where item_id in (:ids)")
            .param("ids", ids.map { it.value })
            .query(PRODUCT_MAPPER)
            .list()
    }

    override fun findRecommendableByCategory(category: Category): List<Product> =
        jdbc.sql("select * from product where category = :category and recommendable")
            .param("category", category.name)
            .query(PRODUCT_MAPPER)
            .list()

    /** 조건이 있을 때만 WHERE에 넣는다 (null 파라미터는 PostgreSQL이 타입을 못 정해 에러가 나기 때문) */
    override fun searchByKeyword(
        keyword: String?,
        categories: Collection<Category>,
        limit: Int,
        offset: Int,
        price: PriceRange,
        order: CatalogSort,
        brand: String?,
        tag: String?,
    ): List<Product> {
        val filter = Filter(keyword, categories, price, brand, tag)
        // 인기도 = Product.popularity() 와 같은 기준 (아마존 평점 수와 리뷰 수 중 큰 값)
        // item_id: 같은 값끼리 순서를 고정해야 쪽을 넘겨도 겹치거나 빠지지 않는다
        val popular = "recommendable desc, greatest(coalesce(rating_number, 0), review_count) desc, item_id"
        val orderBy = when (order) {
            CatalogSort.PRICE_ASC -> "price_krw asc nulls last, item_id"
            CatalogSort.PRICE_DESC -> "price_krw desc nulls last, item_id"
            CatalogSort.POPULAR, CatalogSort.RECOMMENDED -> popular
        }
        val spec = jdbc.sql("select * from product ${filter.where()} order by $orderBy limit :limit offset :offset")
            .param("limit", limit)
            .param("offset", offset)
        return filter.bind(spec).query(PRODUCT_MAPPER).list()
    }

    override fun countByKeyword(
        keyword: String?,
        categories: Collection<Category>,
        price: PriceRange,
        brand: String?,
        tag: String?,
    ): Long {
        val filter = Filter(keyword, categories, price, brand, tag)
        return filter.bind(jdbc.sql("select count(*) from product ${filter.where()}"))
            .query(Long::class.java)
            .single()
    }

    /**
     * 검색·개수가 같이 쓰는 조건. 조건이 있을 때만 WHERE에 넣는다
     * (null 파라미터는 PostgreSQL이 타입을 못 정해 에러가 나기 때문)
     */
    private inner class Filter(
        val keyword: String?,
        val categories: Collection<Category>,
        val price: PriceRange,
        val brand: String?,
        val tag: String?,
    ) {
        fun where(): String {
            val conditions = buildList {
                if (brand != null) add("lower(brand) = lower(:brand)")
                if (tag != null) {
                    add("exists (select 1 from unnest(styles || finishes || materials || color_names || color_bases) t where lower(t) = lower(:tag))")
                }
                if (categories.isNotEmpty()) add("category in (:categories)")
                if (keyword != null) add("name ilike :pattern")
                if (price.min != null) add("price_krw >= :minPrice")
                if (price.max != null) add("price_krw <= :maxPrice")
            }
            return if (conditions.isEmpty()) "" else "where " + conditions.joinToString(" and ")
        }

        fun bind(start: JdbcClient.StatementSpec): JdbcClient.StatementSpec {
            var spec = start
            if (categories.isNotEmpty()) spec = spec.param("categories", categories.map { it.name })
            if (keyword != null) spec = spec.param("pattern", "%${escapeLike(keyword)}%")
            price.min?.let { spec = spec.param("minPrice", it) }
            price.max?.let { spec = spec.param("maxPrice", it) }
            if (brand != null) spec = spec.param("brand", brand)
            if (tag != null) spec = spec.param("tag", tag)
            return spec
        }
    }

    private fun escapeLike(text: String) = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    companion object {
        val PRODUCT_MAPPER = RowMapper { rs: ResultSet, _: Int ->
            val colorNames = rs.textArray("color_names")
            val colorBases = rs.textArray("color_bases")
            Product(
                id = ProductId(rs.getString("item_id")),
                name = rs.getString("name"),
                category = Category(rs.getString("category")),
                attributes = ProductAttributes(
                    styles = rs.textArray("styles").toSet(),
                    finishes = rs.textArray("finishes").toSet(),
                    colors = colorNames.zip(colorBases) { name, base -> Color(name, base) }.toSet(),
                    materials = rs.textArray("materials").toSet(),
                    priceTier = rs.getString("price_tier")?.let(PriceTier::valueOf),
                    brand = rs.getString("brand"),
                ),
                reviewCount = rs.getInt("review_count"),
                imageUrl = rs.getString("image_url"),
                scope = rs.getString("scope"),
                ratingCount = rs.getInt("rating_number"),  // NULL이면 0
                audience = Audience.of(rs.getString("audience")),
                price = rs.getInt("price_krw").takeIf { it > 0 }?.let { Price(it, rs.getBoolean("price_estimated")) },
            )
        }

        private fun ResultSet.textArray(column: String): List<String> =
            (getArray(column)?.array as? Array<*>)?.filterIsInstance<String>().orEmpty()
    }
}

@org.springframework.stereotype.Repository
class JdbcComplementCategoryRepository(
    private val jdbc: JdbcClient,
) : ComplementCategoryRepository {

    override fun targetsOf(anchorCategory: Category): List<Category> =
        jdbc.sql(
            """
            select target_category from complement_category
            where anchor_category = :anchor
            order by sort_order
            """.trimIndent()
        )
            .param("anchor", anchorCategory.name)
            .query { rs, _ -> Category(rs.getString("target_category")) }
            .list()

    override fun anchorCategories(): List<Category> =
        jdbc.sql("select distinct anchor_category from complement_category order by anchor_category")
            .query { rs, _ -> Category(rs.getString("anchor_category")) }
            .list()
}
