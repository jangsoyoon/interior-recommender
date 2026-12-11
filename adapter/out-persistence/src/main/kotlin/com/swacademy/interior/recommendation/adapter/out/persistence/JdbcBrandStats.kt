package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.application.port.out.BrandStats
import com.swacademy.interior.recommendation.application.port.out.BrandStatsPort
import com.swacademy.interior.recommendation.domain.TagCount
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/** 브랜드 소개용 집계. 브랜드 하나의 상품은 많아야 수백 개라 그때그때 센다 */
@Repository
class JdbcBrandStats(
    private val jdbc: JdbcClient,
) : BrandStatsPort {

    override fun statsOf(brand: String): BrandStats? {
        val name = jdbc.sql(
            "select brand from product where lower(brand) = lower(:b) group by brand order by count(*) desc, brand limit 1",
        ).param("b", brand).query(String::class.java).optional().orElse(null) ?: return null

        val head = jdbc.sql(
            """
            select count(*)                                                        as n,
                   count(*) filter (where item_id like 'KR%')                      as domestic,
                   min(price_krw)                                                  as min_price,
                   max(price_krw)                                                  as max_price,
                   percentile_disc(0.5) within group (order by price_krw)          as median_price,
                   sum(greatest(coalesce(rating_number, 0), review_count))         as ratings,
                   sum(average_rating * coalesce(rating_number, review_count))
                     / nullif(sum(coalesce(rating_number, review_count))
                              filter (where average_rating is not null), 0)        as average
            from product where lower(brand) = lower(:b)
            """.trimIndent(),
        ).param("b", brand).query { rs, _ ->
            Head(
                count = rs.getInt("n"),
                domestic = rs.getInt("domestic"),
                min = rs.getObject("min_price") as Int?,
                max = rs.getObject("max_price") as Int?,
                median = rs.getObject("median_price") as Int?,
                ratings = rs.getLong("ratings"),
                average = rs.getBigDecimal("average")?.toDouble(),
            )
        }.single()
        if (head.count == 0) return null

        return BrandStats(
            name = name,
            productCount = head.count,
            domesticCount = head.domestic,
            categories = top("select category as t, count(*) as n from product where lower(brand) = lower(:b) group by category", brand),
            styles = top(unnest("styles"), brand),
            colors = top(unnest("color_bases"), brand),
            materials = top(unnest("materials"), brand),
            minPriceKrw = head.min,
            maxPriceKrw = head.max,
            medianPriceKrw = head.median,
            averageRating = head.average,
            ratingCount = head.ratings,
        )
    }

    /** 배열 컬럼의 값별 상품 수 (같은 상품의 같은 값은 한 번) */
    private fun unnest(column: String) =
        "select t, count(distinct item_id) as n from product, unnest($column) t where lower(brand) = lower(:b) group by t"

    private fun top(sql: String, brand: String): List<TagCount> =
        jdbc.sql("$sql order by n desc, t limit $TOP").param("b", brand)
            .query { rs, _ -> TagCount(rs.getString("t"), rs.getInt("n")) }
            .list()

    private class Head(
        val count: Int,
        val domestic: Int,
        val min: Int?,
        val max: Int?,
        val median: Int?,
        val ratings: Long,
        val average: Double?,
    )

    companion object {
        const val TOP = 5
    }
}
