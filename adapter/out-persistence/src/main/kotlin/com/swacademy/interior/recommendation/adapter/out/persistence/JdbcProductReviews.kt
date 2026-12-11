package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.application.port.out.ProductReviewQueryPort
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductReview
import com.swacademy.interior.recommendation.domain.ReviewSort
import com.swacademy.interior.recommendation.domain.ReviewSummary
import org.postgresql.PGConnection
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import java.nio.file.Files
import java.nio.file.Path

@Repository
class JdbcProductReviews(
    private val jdbcTemplate: JdbcTemplate,
) : ProductReviewQueryPort {

    override fun summaryOf(itemId: ProductId): ReviewSummary {
        val rows = jdbcTemplate.query(
            "select round(rating)::int as star, count(*) as n, sum(rating) as total from (" +
                "select rating from product_review where item_id = ? " +
                "union all select rating::numeric from member_review where item_id = ?" +
                ") r group by round(rating)::int",
            { rs, _ -> Triple(rs.getObject("star") as Int?, rs.getInt("n"), rs.getDouble("total")) },
            itemId.value,
            itemId.value,
        )
        val count = rows.sumOf { it.second }
        if (count == 0) return ReviewSummary.EMPTY
        val rated = rows.filter { it.first != null }
        val ratedCount = rated.sumOf { it.second }
        val average = if (ratedCount == 0) null else rated.sumOf { it.third } / ratedCount
        val distribution = (1..5).associateWith { star -> rated.filter { it.first == star }.sumOf { it.second } }
        return ReviewSummary(count, average, distribution)
    }

    /**
     * 우리 회원 리뷰(구매 인증)를 늘 앞에, 그 안과 학습 데이터 리뷰 안에서 고른 정렬.
     * 회원 리뷰의 이름은 닉네임 (탈퇴한 회원은 member 의 닉네임이 "탈퇴한 회원"으로 바뀌어 있다)
     */
    override fun page(itemId: ProductId, sort: ReviewSort, limit: Int, offset: Int): List<ProductReview> {
        val order = when (sort) {
            ReviewSort.RECENT -> "reviewed_at desc"
            ReviewSort.RATING_HIGH -> "rating desc nulls last, reviewed_at desc"
            ReviewSort.RATING_LOW -> "rating asc nulls last, reviewed_at desc"
        }
        return jdbcTemplate.query(
            "select * from (" +
                "select mr.item_id, 'm:' || mr.member_id as reviewer_id, mr.rating::numeric as rating, mr.title, mr.body, " +
                "mr.updated_at as reviewed_at, m.nickname as reviewer_name, true as verified " +
                "from member_review mr join member m on m.member_id = mr.member_id where mr.item_id = ? " +
                "union all " +
                "select item_id, reviewer_id, rating, title, body, reviewed_at, null as reviewer_name, false as verified " +
                "from product_review where item_id = ?" +
                ") r order by verified desc, $order, reviewer_id limit ? offset ?",
            MAPPER,
            itemId.value,
            itemId.value,
            limit,
            offset,
        )
    }

    companion object {
        private val MAPPER = RowMapper { rs, _ ->
            ProductReview(
                itemId = ProductId(rs.getString("item_id")),
                reviewerId = rs.getString("reviewer_id"),
                rating = rs.getBigDecimal("rating")?.toDouble(),
                title = rs.getString("title"),
                body = rs.getString("body"),
                reviewedAt = rs.getTimestamp("reviewed_at").toInstant(),
                reviewerName = rs.getString("reviewer_name"),
                verified = rs.getBoolean("verified"),
            )
        }
    }
}

/**
 * 상품 리뷰 적재. interior.seed.dir 아래 reviews/product_reviews.csv 가 있으면, 시작할 때 테이블 줄 수와 파일 줄 수를 비교해
 * 다르면 통째로 다시 적재한다 (41만 줄이라 COPY 로 몇 초). 같으면 건너뛴다 (매번 다시 넣지 않게)
 */
@Component
@ConditionalOnProperty(prefix = "interior.seed", name = ["dir"])
class ProductReviewSeeder(
    private val jdbcTemplate: JdbcTemplate,
    private val properties: SeedProperties,
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun run(args: ApplicationArguments) {
        val dir = properties.dir?.takeIf { it.isNotBlank() } ?: return
        val file = Path.of(dir).resolve(FILE)
        if (!Files.isRegularFile(file)) return
        val lines = Files.newBufferedReader(file).use { reader -> CsvRows.count(reader) }
        val loaded = jdbcTemplate.queryForObject("select count(*) from product_review", Long::class.java) ?: 0
        if (loaded == lines) {
            log.info("상품 리뷰 {}개 이미 적재됨 ({})", loaded, file)
            return
        }
        load(file)
        log.info("상품 리뷰 적재 완료: {}개 ({})", lines, file)
    }

    /** 임시 테이블에 COPY → 시각 바꿔서 옮기기. 한 트랜잭션이라 중간에 실패하면 예전 리뷰가 그대로 남는다 */
    private fun load(file: Path) {
        jdbcTemplate.execute(ConnectionCallback { con ->
            val autoCommit = con.autoCommit
            con.autoCommit = false
            try {
                con.createStatement().use { st ->
                    st.execute(
                        "create temp table review_import (item_id text, reviewer_id text, rating numeric, title text, body text, reviewed_at bigint) on commit drop"
                    )
                }
                Files.newBufferedReader(file).use { reader ->
                    con.unwrap(PGConnection::class.java).copyAPI
                        .copyIn("copy review_import from stdin with (format csv, header true)", reader)
                }
                con.createStatement().use { st ->
                    st.execute("delete from product_review")
                    st.execute(
                        "insert into product_review (item_id, reviewer_id, rating, title, body, reviewed_at) " +
                            "select item_id, reviewer_id, rating, title, body, to_timestamp(reviewed_at) from review_import " +
                            "on conflict (item_id, reviewer_id) do nothing"
                    )
                }
                con.commit()
            } catch (e: Exception) {
                con.rollback()
                throw e
            } finally {
                con.autoCommit = autoCommit
            }
        })
    }

    companion object {
        const val FILE = "reviews/product_reviews.csv"
    }
}

/** CSV 데이터 줄 수 (머리글 제외, 따옴표 안 줄바꿈은 한 줄로) */
internal object CsvRows {
    fun count(reader: java.io.Reader): Long {
        var rows = 0L
        var inQuotes = false
        var sawAny = false
        var c = reader.read()
        while (c != -1) {
            val ch = c.toChar()
            sawAny = true
            if (ch == '"') inQuotes = !inQuotes
            else if (ch == '\n' && !inQuotes) rows++
            c = reader.read()
        }
        // 머리글 한 줄 빼기 (마지막 줄에 줄바꿈이 없으면 그 줄을 더한다는 계산은 csv 모듈이 늘 \r\n 으로 끝내므로 생략)
        return if (sawAny) rows - 1 else 0
    }
}
