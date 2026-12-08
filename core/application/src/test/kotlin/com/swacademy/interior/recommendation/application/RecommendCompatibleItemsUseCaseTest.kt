package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeComplementCategoryRepository
import com.swacademy.interior.recommendation.application.fake.FakeImageSimilarityPort
import com.swacademy.interior.recommendation.application.fake.FakeMemberLikesPort
import com.swacademy.interior.recommendation.application.fake.FakePersonalTastePort
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.FakeRoomContextPort
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.black
import com.swacademy.interior.recommendation.application.fake.brown
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.fake.white
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendCompatibleItemsUseCase
import com.swacademy.interior.recommendation.application.service.RecommendCompatibleItemsService
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.PersonalRanking
import com.swacademy.interior.recommendation.domain.PriceTier
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** UseCase 인터페이스 기준으로만 테스트한다 (서비스 구현을 바꿔도 테스트는 그대로). */
class RecommendCompatibleItemsUseCaseTest {

    private val products = FakeProductRepository()
    private val complements = FakeComplementCategoryRepository(mapOf(TABLES to listOf(CHAIRS)))
    private val images = FakeImageSimilarityPort()
    private val rooms = FakeRoomContextPort()
    private val likes = FakeMemberLikesPort()
    private val taste = FakePersonalTastePort()

    private val useCase: RecommendCompatibleItemsUseCase =
        RecommendCompatibleItemsService(products, complements, images, rooms, WeightedCompatibilityScoring.default(), likes, taste)

    private val member = "member-1"

    /** 규칙 점수가 같은 의자 둘 + 회원이 저장한 접시. 취향 모델은 두 번째 의자를 더 좋아한다고 본다 */
    private fun twoEqualChairs(): Triple<Product, Product, Product> {
        val table = product("T1", TABLES, colors = setOf(brown))
        val first = product("C1", CHAIRS, colors = setOf(brown), reviewCount = 100)
        val liked = product("C2", CHAIRS, colors = setOf(brown), reviewCount = 90)
        products.save(table, first, liked)
        images.sameSimilarityFor(table, first, liked)
        val saved = product("P1", Category("Dinnerware"))
        taste.load("spike-v3", mapOf(saved to 1.0, first to 0.1, liked to 0.9))
        return Triple(table, first, liked)
    }

    @Test
    fun `로그인한 회원이 저장한 상품이 있으면 취향에 맞는 의자가 앞선다`() {
        val (table, first, liked) = twoEqualChairs()
        likes.liked(member, product("P1", Category("Dinnerware")))

        val result = useCase.recommend(RecommendCommand(table.id, memberId = member))

        assertThat(result.itemsOf(CHAIRS).map { it.product.id }).containsExactly(liked.id, first.id)
        assertThat(result.itemsOf(CHAIRS).first().breakdown.reasons()).contains(PersonalRanking.NOTE)
        assertThat(result.modelVersion).isEqualTo("${WeightedCompatibilityScoring.default().version}+taste-spike-v3")
    }

    @Test
    fun `로그인하지 않았거나 저장한 상품이 없으면 규칙 순서 그대로다`() {
        val (table, first, liked) = twoEqualChairs()

        val anonymous = useCase.recommend(RecommendCommand(table.id))
        val noSaves = useCase.recommend(RecommendCommand(table.id, memberId = member))

        listOf(anonymous, noSaves).forEach {
            assertThat(it.itemsOf(CHAIRS).map { item -> item.product.id }).containsExactly(first.id, liked.id)
            assertThat(it.modelVersion).isEqualTo(WeightedCompatibilityScoring.default().version)
        }
    }

    @Test
    fun `모델 파일이 없으면 저장한 상품이 있어도 지금처럼 추천한다`() {
        val table = product("T1", TABLES)
        products.save(table, product("C1", CHAIRS))
        likes.liked(member, product("P1", Category("Dinnerware")))

        val result = useCase.recommend(RecommendCommand(table.id, memberId = member))

        assertThat(result.itemsOf(CHAIRS)).hasSize(1)
        assertThat(result.modelVersion).doesNotContain("+")
    }

    @Test
    fun `취향은 규칙 점수 상위 30개 안에서만 본다`() {
        val table = product("T1", TABLES)
        val chairs = (1..40).map { product("C$it", CHAIRS) }
        products.save(table, *chairs.toTypedArray())
        val saved = product("P1", Category("Dinnerware"))
        taste.load("spike-v3", chairs.associateWith { 1.0 } + (saved to 1.0))
        likes.liked(member, saved)

        useCase.recommend(RecommendCommand(table.id, memberId = member))

        assertThat(taste.lastCandidates).hasSize(PersonalRanking.WINDOW)
    }

    @Test
    fun `투톤 식탁에는 두 색이 모두 맞는 의자가 한 색만 맞는 의자보다 앞선다`() {
        val table = product("T1", TABLES, colors = setOf(brown, black))
        val twoTone = product("C1", CHAIRS, colors = setOf(black, brown))
        val oneTone = product("C2", CHAIRS, colors = setOf(white, brown))
        products.save(table, twoTone, oneTone)
        images.sameSimilarityFor(table, twoTone, oneTone)

        val result = useCase.recommend(RecommendCommand(table.id))

        assertThat(result.itemsOf(CHAIRS).map { it.product.id })
            .containsExactly(twoTone.id, oneTone.id)
    }

    @Test
    fun `이미지가 더 비슷한 의자가 앞선다`() {
        val table = product("T1", TABLES, colors = setOf(brown))
        val similar = product("C1", CHAIRS, colors = setOf(brown))
        val different = product("C2", CHAIRS, colors = setOf(brown))
        products.save(table, similar, different)
        images.register(table, similar, 0.9)
        images.register(table, different, 0.3)

        val result = useCase.recommend(RecommendCommand(table.id))

        assertThat(result.itemsOf(CHAIRS).first().product.id).isEqualTo(similar.id)
    }

    @Test
    fun `어울림 점수가 같으면 리뷰가 많은 상품이 먼저 온다`() {
        val table = product("T1", TABLES, colors = setOf(brown))
        val few = product("C1", CHAIRS, colors = setOf(brown), reviewCount = 2)
        val many = product("C2", CHAIRS, colors = setOf(brown), reviewCount = 10)
        products.save(table, few, many)
        images.sameSimilarityFor(table, few, many)

        val result = useCase.recommend(RecommendCommand(table.id))

        assertThat(result.itemsOf(CHAIRS).map { it.product.id }).containsExactly(many.id, few.id)
    }

    @Test
    fun `카테고리 인기 상위 20퍼센트가 아닌 상품은 숨은 상품으로 표시된다`() {
        val table = product("T1", TABLES)
        val chairs = listOf(1, 1, 1, 1, 50).mapIndexed { i, reviews ->
            product("C$i", CHAIRS, reviewCount = reviews)
        }
        products.save(table, *chairs.toTypedArray())

        val result = useCase.recommend(RecommendCommand(table.id))

        val hiddenById = result.itemsOf(CHAIRS).associate { it.product.id to it.hiddenGem }
        assertThat(hiddenById[ProductId("C4")]).isFalse()   // 리뷰 50개
        assertThat(hiddenById[ProductId("C0")]).isTrue()    // 리뷰 1개
    }

    @Test
    fun `topN개까지만 추천한다`() {
        val table = product("T1", TABLES)
        val chairs = (1..10).map { product("C$it", CHAIRS) }
        products.save(table, *chairs.toTypedArray())

        val result = useCase.recommend(RecommendCommand(table.id, topN = 3))

        assertThat(result.itemsOf(CHAIRS)).hasSize(3)
    }

    @Test
    fun `공간 분석이 있으면 공간 스타일과 색에 맞는 의자가 앞선다`() {
        val table = product("T1", TABLES, styles = setOf("Traditional", "Farmhouse"), colors = setOf(brown))
        val traditional = product("C1", CHAIRS, styles = setOf("Traditional"), colors = setOf(black))
        val farmhouse = product("C2", CHAIRS, styles = setOf("Farmhouse"), colors = setOf(white))
        products.save(table, traditional, farmhouse)
        images.sameSimilarityFor(table, traditional, farmhouse)
        rooms.completed("room-1", RoomContext(styles = setOf("Farmhouse"), colors = setOf("White", "Brown")))

        val result = useCase.recommend(RecommendCommand(table.id, analysisId = "room-1"))

        assertThat(result.roomApplied).isTrue()
        assertThat(result.itemsOf(CHAIRS).first().product.id).isEqualTo(farmhouse.id)
        assertThat(result.itemsOf(CHAIRS).first().breakdown.reasons()).contains("공간 스타일 Farmhouse", "공간 색상 White")
    }

    @Test
    fun `공간 분석이 아직 안 끝났으면 공간 없이 추천하고 반영 여부를 알려 준다`() {
        val table = product("T1", TABLES)
        products.save(table, product("C1", CHAIRS))
        rooms.pending("room-2")

        val result = useCase.recommend(RecommendCommand(table.id, analysisId = "room-2"))

        assertThat(result.roomApplied).isFalse()
        assertThat(result.itemsOf(CHAIRS)).hasSize(1)
    }

    @Test
    fun `추천 결과에는 추천 ID와 점수 규칙 버전이 담긴다`() {
        val table = product("T1", TABLES)
        products.save(table, product("C1", CHAIRS))

        val result = useCase.recommend(RecommendCommand(table.id))

        assertThat(result.recommendationId).isNotBlank()
        assertThat(result.modelVersion).isEqualTo(WeightedCompatibilityScoring.default().version)
    }

    /** 규칙 점수가 같은 의자 셋. 학습 모델은 두 번째 의자가 식탁과 더 어울린다고 본다. 세 번째는 모델에 없다 */
    private fun pairedChairs(scope: String): List<Product> {
        val table = product("T1", TABLES, colors = setOf(brown), scope = scope)
        val popular = product("C1", CHAIRS, colors = setOf(brown), reviewCount = 100, scope = scope)
        val paired = product("C2", CHAIRS, colors = setOf(brown), reviewCount = 90, scope = scope)
        val unknown = product("C3", CHAIRS, colors = setOf(brown), reviewCount = 80, scope = scope)
        products.save(table, popular, paired, unknown)
        images.sameSimilarityFor(table, popular, paired, unknown)
        taste.pairs("spike-v3", table, mapOf(popular to 0.1, paired to 0.9))
        return listOf(table, popular, paired, unknown)
    }

    @Test
    fun `다이닝이면 학습 모델이 식탁과 어울린다고 본 의자가 앞선다`() {
        val (table, popular, paired, unknown) = pairedChairs("dining_furniture")

        val result = useCase.recommend(RecommendCommand(table.id))

        // 모델에 없는 의자는 중립(0.5)이라 어울림 낮은 의자(0)보다는 앞선다
        assertThat(result.itemsOf(CHAIRS).map { it.product.id }).containsExactly(paired.id, unknown.id, popular.id)
        assertThat(result.itemsOf(CHAIRS).first().breakdown.reasons()).contains("함께 고르는 조합 1.00")
        assertThat(result.modelVersion).isEqualTo("${WeightedCompatibilityScoring.default().version}+pair-spike-v3")
    }

    @Test
    fun `다이닝이 아닌 품목에는 학습 모델 어울림을 쓰지 않는다`() {
        val (table, popular, paired, unknown) = pairedChairs("room_furniture")

        val result = useCase.recommend(RecommendCommand(table.id))

        assertThat(result.itemsOf(CHAIRS).map { it.product.id }).containsExactly(popular.id, paired.id, unknown.id)
        assertThat(result.modelVersion).isEqualTo(WeightedCompatibilityScoring.default().version)
    }

    @Test
    fun `기준 상품과 같은 가격대의 조합을 가격과 상관없는 조합과 따로 준다`() {
        val table = product("T1", TABLES, priceTier = PriceTier.PREMIUM)
        val cheap = product("C1", CHAIRS, reviewCount = 100, priceTier = PriceTier.BUDGET)
        val samePrice = product("C2", CHAIRS, reviewCount = 50, priceTier = PriceTier.PREMIUM)
        val unknownPrice = product("C3", CHAIRS, reviewCount = 200)
        products.save(table, cheap, samePrice, unknownPrice)

        val result = useCase.recommend(RecommendCommand(table.id))

        assertThat(result.offersSamePrice()).isTrue()
        assertThat(result.itemsOf(CHAIRS).map { it.product.id }).contains(cheap.id, samePrice.id, unknownPrice.id)
        // 가격을 모르는 의자와 다른 가격대 의자는 같은 가격대 줄에 들어가지 않는다
        assertThat(result.samePriceItemsOf(CHAIRS).map { it.product.id }).containsExactly(samePrice.id)
    }

    @Test
    fun `기준 상품의 가격을 모르면 같은 가격대 조합은 비어 있다`() {
        val table = product("T1", TABLES)
        products.save(table, product("C1", CHAIRS, priceTier = PriceTier.PREMIUM))

        val result = useCase.recommend(RecommendCommand(table.id))

        assertThat(result.offersSamePrice()).isFalse()
        assertThat(result.itemsOf(CHAIRS)).hasSize(1)
        assertThat(result.samePriceItemsOf(CHAIRS)).isEmpty()
    }

    @Test
    fun `기준 상품이 없으면 ProductNotFound 예외가 난다`() {
        assertThatThrownBy { useCase.recommend(RecommendCommand(ProductId("NOPE"))) }
            .isInstanceOf(RecommendationException.ProductNotFound::class.java)
    }

    @Test
    fun `함께 추천할 품목이 정의되지 않았으면 NoComplementCategory 예외가 난다`() {
        val rug = product("R1", Category("Rugs"))
        products.save(rug)

        assertThatThrownBy { useCase.recommend(RecommendCommand(rug.id)) }
            .isInstanceOf(RecommendationException.NoComplementCategory::class.java)
    }
}
