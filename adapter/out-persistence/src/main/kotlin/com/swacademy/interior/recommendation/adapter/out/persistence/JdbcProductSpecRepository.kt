package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.application.port.out.ProductSpecRepository
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductSpec
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.simple.JdbcClient
import java.sql.ResultSet

@org.springframework.stereotype.Repository
class JdbcProductSpecRepository(
    private val jdbc: JdbcClient,
) : ProductSpecRepository {

    override fun findAllByIds(ids: Collection<ProductId>): List<ProductSpec> {
        if (ids.isEmpty()) return emptyList()
        return jdbc.sql("select * from product_spec where item_id in (:ids)")
            .param("ids", ids.map { it.value })
            .query(MAPPER)
            .list()
    }

    companion object {
        private fun ResultSet.int(column: String): Int? = getInt(column).takeUnless { wasNull() }

        private val MAPPER = RowMapper { rs, _ ->
            ProductSpec(
                productId = ProductId(rs.getString("item_id")),
                widthCm = rs.int("width_cm"),
                depthCm = rs.int("depth_cm"),
                heightCm = rs.int("height_cm"),
                drawers = rs.int("drawers"),
                shelves = rs.int("shelves"),
                doors = rs.int("doors"),
                storage = rs.int("storage"),
                seats = rs.int("seats"),
                assembly = rs.getString("assembly"),
                tone = rs.int("tone"),
                size = rs.getString("size"),
                highlights = (rs.getArray("highlights")?.array as? Array<*>)?.filterIsInstance<String>().orEmpty(),
            )
        }
    }
}
