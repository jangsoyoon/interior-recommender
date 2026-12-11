package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.recommendation.domain.ReviewSort
import com.swacademy.interior.recommendation.application.port.out.ProductReviewQueryPort
import com.swacademy.interior.recommendation.application.port.out.ComplementCategoryRepository
import com.swacademy.interior.recommendation.application.port.out.ProductRepository
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.Color
import com.swacademy.interior.recommendation.domain.PriceTier
import com.swacademy.interior.recommendation.domain.Price
import com.swacademy.interior.recommendation.domain.ProductId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.ComponentScan
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.nio.file.Path

/**
 * 실제 PostgreSQL(Testcontainers)에 Flyway로 테이블을 만들고, CSV 적재 → 조회까지 확인한다.
 * Docker가 실행 중이어야 한다.
 *
 * 저장소는 port.out 인터페이스(ProductRepository, ComplementCategoryRepository)로 주입받아 검증한다.
 */
@SpringBootTest(classes = [CatalogPersistenceIntegrationTest.TestApplication::class])
class CatalogPersistenceIntegrationTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @ComponentScan(basePackageClasses = [PersistenceConfig::class])
    class TestApplication

    @Autowired lateinit var products: ProductRepository
    @Autowired lateinit var complements: ComplementCategoryRepository
    @Autowired lateinit var seeder: CatalogSeeder
    @Autowired lateinit var jdbc: JdbcTemplate

    @Test
    fun `상품 속성이 도메인 모델로 복원된다`() {
        val table = products.findById(ProductId("T1"))!!

        assertThat(table.category).isEqualTo(Category("Tables"))
        assertThat(table.attributes.styles).containsExactlyInAnyOrder("Traditional", "Farmhouse")
        assertThat(table.attributes.colors).containsExactlyInAnyOrder(Color("Walnut", "Brown"), Color("Black", "Black"))
        assertThat(table.attributes.priceTier).isEqualTo(PriceTier.PREMIUM)
        assertThat(table.attributes.brand).isEqualTo("East West")
        assertThat(table.reviewCount).isEqualTo(12)
        assertThat(table.ratingCount).isEqualTo(120)
        assertThat(table.popularity()).isEqualTo(120)
    }

    @Test
    fun `빈 속성과 없는 가격대는 빈 값으로 복원된다`() {
        val chair = products.findById(ProductId("C2"))!!

        assertThat(chair.attributes.finishes).isEmpty()
        assertThat(chair.attributes.priceTier).isNull()
        assertThat(chair.attributes.brand).isNull()
    }

    @Test
    fun `판매가와 예상가 여부가 복원되고, 가격이 없으면 null이다`() {
        assertThat(products.findById(ProductId("T1"))!!.price).isEqualTo(Price(252_000, estimated = false))
        assertThat(products.findById(ProductId("C1"))!!.price).isEqualTo(Price(232_900, estimated = true))
        assertThat(products.findById(ProductId("C2"))!!.price).isNull()
    }

    @Test
    fun `없는 상품은 null이다`() {
        assertThat(products.findById(ProductId("NOPE"))).isNull()
    }

    @Test
    fun `추천 후보 조회는 품질 필터를 통과한 상품만 돌려준다`() {
        val chairs = products.findRecommendableByCategory(Category("Chairs"))

        assertThat(chairs.map { it.id }).containsExactly(ProductId("C1"))
    }

    @Test
    fun `품목 연결표는 정해진 순서대로 돌려준다`() {
        assertThat(complements.targetsOf(Category("Tables")))
            .containsExactly(Category("Chairs"), Category("Place Mats"))
    }

    @Test
    fun `여러 상품을 한 번에 찾고 없는 번호는 빠진다`() {
        val found = products.findAllByIds(listOf(ProductId("T1"), ProductId("C1"), ProductId("NOPE")))

        assertThat(found.map { it.id.value }).containsExactlyInAnyOrder("T1", "C1")
        assertThat(products.findAllByIds(emptyList())).isEmpty()
    }

    @Test
    fun `적재를 다시 실행해도 결과가 같다`() {
        seeder.run(DefaultApplicationArguments())

        assertThat(jdbc.queryForObject("select count(*) from product", Int::class.java)).isEqualTo(4)
        assertThat(jdbc.queryForObject("select count(*) from complement_category", Int::class.java)).isEqualTo(2)
    }

    @Test
    fun `CSV에 없는 예전 상품은 다시 적재할 때 지운다`() {
        jdbc.update(
            """
            insert into product (item_id, name, title, category, scope, review_count, recommendable,
                                 styles, finishes, color_names, color_bases, materials)
            values ('OLD', 'Old Chair', 'Old Chair', 'Chairs', 'dining_furniture', 99, true,
                    '{}', '{}', '{}', '{}', '{}')
            """.trimIndent()
        )
        assertThat(products.findById(ProductId("OLD"))).isNotNull()

        seeder.run(DefaultApplicationArguments())

        assertThat(products.findById(ProductId("OLD"))).isNull()
        assertThat(jdbc.queryForObject("select count(*) from product", Int::class.java)).isEqualTo(4)
    }

    @Test
    fun `검색어와 카테고리로 찾고 추천 가능한 상품을 먼저 돌려준다`() {
        val chairs = products.searchByKeyword("chair", listOf(Category("Chairs")), 10)

        assertThat(chairs.map { it.id }).containsExactly(ProductId("C1"), ProductId("C2"))
        assertThat(products.searchByKeyword("oval", emptyList(), 10).single().imageUrl).isEqualTo("http://img/t1.jpg")
        assertThat(products.searchByKeyword("100%_", emptyList(), 10)).isEmpty()
    }

    @Test
    fun `같은 폴더의 조달청 상품 파일도 함께 적재한다`() {
        val sofa = products.findById(ProductId("KR26424631"))!!

        assertThat(sofa.category).isEqualTo(Category("Sofas"))
        assertThat(sofa.price).isEqualTo(Price(600_000, estimated = false))
        assertThat(sofa.attributes.brand).isEqualTo("뉴퍼스")
    }

    @Autowired lateinit var reviews: ProductReviewQueryPort

    @Test
    fun `상품 리뷰를 적재하고 요약과 정렬된 목록을 돌려준다 (본문의 쉼표·줄바꿈 그대로)`() {
        val summary = reviews.summaryOf(ProductId("T1"))

        assertThat(summary.count).isEqualTo(3)
        assertThat(summary.average).isEqualTo(3.5)
        assertThat(summary.distribution).containsEntry(5, 1).containsEntry(2, 1).containsEntry(1, 0)
        assertThat(reviews.page(ProductId("T1"), ReviewSort.RECENT, 10, 0).map { it.reviewerId }).containsExactly("U2", "U3", "U1")
        assertThat(reviews.page(ProductId("T1"), ReviewSort.RATING_HIGH, 10, 0).map { it.reviewerId }).containsExactly("U1", "U2", "U3")
        assertThat(reviews.page(ProductId("T1"), ReviewSort.RECENT, 1, 2).single().body).isEqualTo("Great table, sturdy\r\nand pretty")
        assertThat(reviews.summaryOf(ProductId("NOPE")).count).isZero()
    }

    @Test
    fun `리뷰 파일 줄 수와 테이블이 같으면 다시 적재하지 않는다`() {
        jdbc.update("update product_review set title = 'kept' where reviewer_id = 'U2'")

        reviewSeeder.run(DefaultApplicationArguments())

        assertThat(jdbc.queryForObject("select title from product_review where reviewer_id = 'U2'", String::class.java)).isEqualTo("kept")
    }

    @Autowired lateinit var reviewSeeder: ProductReviewSeeder

    @Test
    fun `기준 품목 목록을 돌려준다`() {
        assertThat(complements.anchorCategories()).containsExactly(Category("Tables"))
    }

    companion object {
        private val seedDir: Path = Files.createTempDirectory("catalog-seed").also { dir ->
            Files.writeString(
                dir.resolve("products.csv"),
                """
                item_id,name,title,category,scope,image_url,review_count,average_rating,rating_number,recommendable,styles,finishes,color_names,color_bases,materials,price_tier,brand,attributes,price_usd,price_krw,price_estimated
                T1,Oval Table,"Oval Table, Cherry and Black",Tables,dining_furniture,http://img/t1.jpg,12,4.5,120,true,Traditional|Farmhouse,Dark Wood,Walnut|Black,Brown|Black,Wood,PREMIUM,East West,{},179.99,252000,false
                C1,Slat Chair,"Slat Chair, Set of 2",Chairs,dining_furniture,,3,4.6,40,true,Traditional,Dark Wood,Black,Black,Wood,MID_RANGE,East West,{},,232900,true
                C2,Cheap Chair,Cheap Chair,Chairs,dining_furniture,,1,3.1,5,false,Modern,,White,White,Plastic,,,{},,,
                """.trimIndent() + "\n",
            )
            Files.writeString(
                dir.resolve("products_kr.csv"),
                """
                item_id,name,title,category,scope,image_url,review_count,average_rating,rating_number,recommendable,audience,styles,finishes,color_names,color_bases,materials,price_tier,brand,attributes,price_usd,price_krw,price_estimated
                KR26424631,3인용 소파 NF21-SF03 (1800×509×700mm),뉴퍼스 3인용 소파 NF21-SF03 (1800×509×700mm),Sofas,living_room_furniture,https://shop.g2b.go.kr/x.jpg,0,,,false,ADULT,,,,,,MID_RANGE,뉴퍼스,{},,600000,false
                """.trimIndent() + "\n",
            )
            Files.createDirectories(dir.resolve("reviews"))
            Files.writeString(
                dir.resolve("reviews/product_reviews.csv"),
                "item_id,user_id,rating,title,body,reviewed_at\r\n" +
                    "T1,U1,5.0,Love it,\"Great table, sturdy\r\nand pretty\",1600000000\r\n" +
                    "T1,U2,2.0,Meh,Wobbly,1700000000\r\n" +
                    "T1,U3,,No stars,Just ok,1650000000\r\n" +
                    "C1,U1,4.0,Nice,Comfy,1600000000\r\n",
            )
            Files.writeString(
                dir.resolve("complements.csv"),
                """
                anchor_category,target_category,sort_order
                Tables,Chairs,0
                Tables,Place Mats,1
                """.trimIndent() + "\n",
            )
        }

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            // Testcontainers JDBC URL: 테스트가 시작될 때 PostgreSQL 컨테이너를 자동으로 띄운다
            registry.add("spring.datasource.url") { "jdbc:tc:postgresql:16-alpine:///interior" }
            registry.add("interior.seed.dir") { seedDir.toString() }
        }
    }
}
