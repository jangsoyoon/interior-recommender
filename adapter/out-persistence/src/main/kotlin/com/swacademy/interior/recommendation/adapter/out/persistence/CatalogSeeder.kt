package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.domain.Audience
import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVRecord
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.nio.file.Files
import java.nio.file.Path
import java.sql.PreparedStatement
import java.sql.Types

/**
 * 파이썬 파이프라인 결과(out/backend/products.csv, complements.csv)를 PostgreSQL에 적재한다.
 * 같은 폴더에 products_kr.csv(조달청 나라장터 상품, scripts/g2b_to_catalog.py)가 있으면 함께 적재한다 (열은 같다).
 * interior.seed.dir 이 설정됐을 때만 동작하고, 여러 번 실행해도 결과가 같다.
 *
 * 두 파일을 한 트랜잭션으로 바꾼다 (카테고리 이름이 바뀌어도 상품과 품목 연결표가 함께 바뀌게).
 *  - 상품: CSV에 있는 것은 upsert, CSV에 없는 예전 상품은 삭제 (카탈로그가 줄어들어도 옛 상품이 추천에 남지 않게)
 *  - 품목 연결표: 통째로 교체
 * 행동 기록(interaction_event)은 상품을 외래 키로 참조하지 않아서, 상품이 빠져도 기록은 그대로 남는다.
 */
@Component
@ConditionalOnProperty(prefix = "interior.seed", name = ["dir"])
class CatalogSeeder(
    private val jdbcTemplate: JdbcTemplate,
    private val properties: SeedProperties,
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    override fun run(args: ApplicationArguments) {
        val configured = properties.dir?.takeIf { it.isNotBlank() } ?: return
        val dir = Path.of(configured)
        val (products, removed) = seedProducts(listOf(dir.resolve("products.csv")) + optional(dir.resolve(KOREAN_PRODUCTS)))
        val complements = seedComplements(listOf(dir.resolve("complements.csv")) + optional(dir.resolve(KOREAN_COMPLEMENTS)))
        val specs = optional(dir.resolve(SPECS)).firstOrNull()?.let(::seedSpecs) ?: 0
        val descriptions = optional(dir.resolve(DESCRIPTIONS)).firstOrNull()?.let(::seedDescriptions) ?: 0
        log.info("상품 설명 글 {}개", descriptions)
        log.info("카탈로그 적재 완료: 상품 {}개 (빠진 예전 상품 {}개 삭제), 품목 연결 {}건, 스펙 {}개 ({})", products, removed, complements, specs, dir)
    }

    private fun optional(file: Path): List<Path> = if (Files.isRegularFile(file)) listOf(file) else emptyList()

    /** @return (적재한 상품 수, 어느 CSV 에도 없어 삭제한 예전 상품 수) */
    private fun seedProducts(files: List<Path>): Pair<Int, Int> {
        val main = readCsv(files.first())
        require(main.isNotEmpty()) { "products.csv 가 비어 있습니다. 카탈로그를 통째로 지우지 않도록 적재를 멈춥니다: ${files.first()}" }
        val records = main + files.drop(1).flatMap { file ->
            readCsv(file).also { log.info("추가 상품 파일 {}: {}개", file.fileName, it.size) }
        }
        val duplicates = records.groupingBy { it["item_id"] }.eachCount().filterValues { it > 1 }.keys
        require(duplicates.isEmpty()) { "상품 파일끼리 item_id 가 겹칩니다: ${duplicates.take(5)}" }
        jdbcTemplate.batchUpdate(UPSERT_PRODUCT, records, BATCH_SIZE) { ps, r -> bindProduct(ps, r) }
        val ids = records.map { it["item_id"] }.toTypedArray()
        val removed = jdbcTemplate.update("delete from product where not (item_id = any(?))") { ps ->
            ps.setArray(1, ps.connection.createArrayOf("text", ids))
        }
        return records.size to removed
    }

    /**
     * 품목 연결표. complements_kr.csv(조달청 새 품목, scripts/kr_complements.py)가 있으면 함께 넣는다.
     * 같은 기준 품목이 두 파일에 다 있으면 앞 파일(아마존 연결표)을 쓴다
     */
    private fun seedComplements(files: List<Path>): Int {
        val anchors = mutableSetOf<String>()
        val records = files.flatMap { file ->
            val rows = readCsv(file)
            val fresh = rows.filter { it["anchor_category"] !in anchors }
            anchors += rows.map { it["anchor_category"] }
            fresh
        }
        jdbcTemplate.update("delete from complement_category")
        jdbcTemplate.batchUpdate(
            "insert into complement_category (anchor_category, target_category, sort_order) values (?, ?, ?)",
            records, BATCH_SIZE,
        ) { ps, r ->
            ps.setString(1, r["anchor_category"])
            ps.setString(2, r["target_category"])
            ps.setInt(3, r["sort_order"].toInt())
        }
        return records.size
    }

    /** 상품 스펙(product_specs.csv)을 통째로 바꾼다. 카탈로그에 없는 상품의 스펙은 넣지 않는다 */
    private fun seedSpecs(file: Path): Int {
        val known = jdbcTemplate.queryForList("select item_id from product", String::class.java).toHashSet()
        val records = readCsv(file).filter { it["item_id"] in known }
        jdbcTemplate.update("delete from product_spec")
        jdbcTemplate.batchUpdate(
            """
            insert into product_spec (item_id, width_cm, depth_cm, height_cm, drawers, shelves, doors, storage, seats,
                                      assembly, tone, size, highlights)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            records, BATCH_SIZE,
        ) { ps, r ->
            ps.setString(1, r["item_id"])
            listOf("width_cm", "depth_cm", "height_cm", "drawers", "shelves", "doors", "storage", "seats").forEachIndexed { i, col ->
                r[col].toIntOrNull()?.let { ps.setInt(i + 2, it) } ?: ps.setNull(i + 2, Types.INTEGER)
            }
            ps.setNullableString(10, r["assembly"])
            r["tone"].toIntOrNull()?.let { ps.setInt(11, it) } ?: ps.setNull(11, Types.INTEGER)
            ps.setNullableString(12, r["size"])
            ps.setTextArray(13, r["highlights"])
        }
        return records.size
    }

    /** 상품 설명 글(product_descriptions.csv)을 통째로 바꾼다. 카탈로그에 없는 상품은 넣지 않는다 */
    private fun seedDescriptions(file: Path): Int {
        val known = jdbcTemplate.queryForList("select item_id from product", String::class.java).toHashSet()
        val records = readCsv(file).filter { it["item_id"] in known && it["body"].isNotBlank() }
        jdbcTemplate.update("delete from product_description")
        // reviews 열은 리뷰 근거를 넣은 뒤(export_descriptions.py)부터 있다. 없으면 빈 글
        val hasReviews = records.firstOrNull()?.isMapped("reviews") == true
        jdbcTemplate.batchUpdate("insert into product_description (item_id, source, body, reviews) values (?, ?, ?, ?)", records, BATCH_SIZE) { ps, r ->
            ps.setString(1, r["item_id"])
            ps.setString(2, r["source"])
            ps.setString(3, r["body"])
            ps.setString(4, if (hasReviews) r["reviews"] else "")
        }
        return records.size
    }

    private fun bindProduct(ps: PreparedStatement, r: CSVRecord) {
        ps.setString(1, r["item_id"])
        ps.setString(2, r["name"])
        ps.setString(3, r["title"])
        ps.setString(4, r["category"])
        ps.setString(5, r["scope"])
        ps.setNullableString(6, r["image_url"])
        ps.setInt(7, r["review_count"].toInt())
        r["average_rating"].toBigDecimalOrNull()?.let { ps.setBigDecimal(8, it) } ?: ps.setNull(8, Types.NUMERIC)
        r["rating_number"].toIntOrNull()?.let { ps.setInt(9, it) } ?: ps.setNull(9, Types.INTEGER)
        ps.setBoolean(10, r["recommendable"].toBoolean())
        ps.setTextArray(11, r["styles"])
        ps.setTextArray(12, r["finishes"])
        ps.setTextArray(13, r["color_names"])
        ps.setTextArray(14, r["color_bases"])
        ps.setTextArray(15, r["materials"])
        ps.setNullableString(16, r["price_tier"])
        ps.setNullableString(17, r["brand"])
        // 예전 내보내기 파일에는 audience 칸이 없다 → 어른용
        ps.setString(18, Audience.of(if (r.isMapped("audience")) r["audience"] else null).name)
        // 가격 칸은 scripts/product_prices.py 가 더한다. 예전 파일이면 가격 없음
        val krw = if (r.isMapped("price_krw")) r["price_krw"].toIntOrNull() else null
        krw?.let { ps.setInt(19, it) } ?: ps.setNull(19, Types.INTEGER)
        ps.setBoolean(20, r.isMapped("price_estimated") && r["price_estimated"].toBoolean())
    }

    private fun PreparedStatement.setNullableString(index: Int, value: String) =
        if (value.isBlank()) setNull(index, Types.VARCHAR) else setString(index, value)

    /** CSV의 "A|B|C" → PostgreSQL text[] */
    private fun PreparedStatement.setTextArray(index: Int, value: String) {
        val items = if (value.isBlank()) emptyArray() else value.split("|").toTypedArray()
        setArray(index, connection.createArrayOf("text", items))
    }

    private fun readCsv(file: Path): List<CSVRecord> =
        Files.newBufferedReader(file).use { reader ->
            CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get()
                .parse(reader).records
        }

    companion object {
        private const val BATCH_SIZE = 500
        const val KOREAN_PRODUCTS = "products_kr.csv"
        const val KOREAN_COMPLEMENTS = "complements_kr.csv"
        /** 상품 스펙 (interior-data scripts/extract_specs.py export). 없으면 적재하지 않는다 */
        const val SPECS = "product_specs.csv"
        /** 상품 설명 글 (interior-data scripts/export_descriptions.py). 없으면 적재하지 않는다 */
        const val DESCRIPTIONS = "product_descriptions.csv"

        private val UPSERT_PRODUCT = """
            insert into product (item_id, name, title, category, scope, image_url, review_count,
                                 average_rating, rating_number, recommendable,
                                 styles, finishes, color_names, color_bases, materials, price_tier, brand, audience,
                                 price_krw, price_estimated)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            on conflict (item_id) do update set
                name = excluded.name, title = excluded.title, category = excluded.category,
                scope = excluded.scope, image_url = excluded.image_url, review_count = excluded.review_count,
                average_rating = excluded.average_rating, rating_number = excluded.rating_number,
                recommendable = excluded.recommendable, styles = excluded.styles, finishes = excluded.finishes,
                color_names = excluded.color_names, color_bases = excluded.color_bases,
                materials = excluded.materials, price_tier = excluded.price_tier, brand = excluded.brand,
                audience = excluded.audience, price_krw = excluded.price_krw,
                price_estimated = excluded.price_estimated
        """.trimIndent()
    }
}
