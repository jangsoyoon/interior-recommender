package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.application.port.out.ProductDescriptionRepository
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.ProductDescriptionHit
import com.swacademy.interior.recommendation.domain.ProductId
import org.springframework.jdbc.core.simple.JdbcClient

@org.springframework.stereotype.Repository
class JdbcProductDescriptionRepository(
    private val jdbc: JdbcClient,
) : ProductDescriptionRepository {

    override fun findBody(id: ProductId): String? =
        jdbc.sql("select body from product_description where item_id = :id")
            .param("id", id.value)
            .query(String::class.java)
            .optional()
            .orElse(null)

    override fun findReviews(id: ProductId): String? =
        jdbc.sql("select reviews from product_description where item_id = :id")
            .param("id", id.value)
            .query(String::class.java)
            .optional()
            .orElse(null)

    /**
     * websearch_to_tsquery: "pet hair resistant" 처럼 낱말을 그대로 넣어도 되고 OR 도 쓸 수 있다.
     * 관련도(ts_rank_cd) 순, 같으면 인기 순. 짧은 글은 ts_headline 으로 찾은 낱말 둘레만
     */
    override fun search(query: String, categories: Set<Category>, limit: Int): List<ProductDescriptionHit> {
        val byCategory = if (categories.isEmpty()) "" else "and p.category in (:categories)"
        // 먼저 순위로 limit 개를 고르고, 그 상품들만 ts_headline 을 만든다 (글 전체에 만들면 느리다)
        val spec = jdbc.sql(
            """
            with q as (select websearch_to_tsquery('english', :query) as q),
            top as (
                select d.item_id, d.body, d.reviews, ts_rank_cd(d.tsv, q.q) as rank, coalesce(p.rating_number, 0) as popularity
                from product_description d
                join product p on p.item_id = d.item_id, q
                where d.tsv @@ q.q and p.recommendable $byCategory
                order by rank desc, popularity desc
                limit :limit
            )
            select top.item_id, top.rank,
                   ts_headline('english', top.body, q.q, 'MaxWords=28, MinWords=12, MaxFragments=2, FragmentDelimiter=" … ", StartSel="", StopSel=""') as snippet,
                   case when to_tsvector('english', top.reviews) @@ q.q
                        then ts_headline('english', top.reviews, q.q, 'MaxWords=30, MinWords=10, MaxFragments=1, StartSel="", StopSel=""')
                   end as review_snippet
            from top, q
            order by top.rank desc, top.popularity desc
            """.trimIndent(),
        ).param("query", query).param("limit", limit)
        return (if (categories.isEmpty()) spec else spec.param("categories", categories.map { it.name }))
            .query { rs, _ -> ProductDescriptionHit(ProductId(rs.getString("item_id")), rs.getString("snippet"), rs.getDouble("rank"), rs.getString("review_snippet")) }
            .list()
    }
}
