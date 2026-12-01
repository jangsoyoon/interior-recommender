package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeComplementCategoryRepository
import com.swacademy.interior.recommendation.application.fake.FakeImageSimilarityPort
import com.swacademy.interior.recommendation.application.fake.FakeLearnedSimilarityPort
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
import com.swacademy.interior.recommendation.domain.CompatibilityWeights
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
    private val learned = FakeLearnedSimilarityPort()

    private val useCase: RecommendCompatibleItemsUseCase =
        RecommendCompatibleItemsService(products, complements, images, rooms, learned, WeightedCompatibilityScoring.default())

    /** 학습 모델 가중치를 켜 둔 추천 (평가 전이라 기본은 0) */
    private fun useCaseWithLearned(weight: Double): RecommendCompatibleItemsUseCase =
        RecommendCompatibleItemsService(products, complements, images, rooms, learned,
            WeightedCompatibilityScoring(CompatibilityWeights(learned = weight)))

    @Test
    fun `학습 모델 가중치가 켜져 있고 파일이 있으면 모델이 가깝다고 본 의자가 앞선다`() {
        val table = product("T1", TABLES)
        val near = product("C1", CHAIRS)
        val far = product("C2", CHAIRS)
        products.save(table, near, far)
        learned.load("spike-test", mapOf((table to near) to 0.9, (table to far) to 0.1))

        val result = useCaseWithLearned(6.0).recommend(RecommendCommand(table.id))

        assertThat(result.itemsOf(CHAIRS).first().product.id).isEqualTo(near.id)
        assertThat(result.itemsOf(CHAIRS).first().breakdown.reasons()).contains("함께 고른 패턴 1.00")
        assertThat(result.modelVersion).endsWith("+spike-test")
    }

    @Test
    fun `가중치가 0이면 파일이 있어도 학습 모델은 추천에 영향이 없다`() {
        val table = product("T1", TABLES)
        products.save(table, product("C1", CHAIRS))
        learned.load("spike-test", emptyMap())

        val result = useCase.recommend(RecommendCommand(table.id))

        assertThat(result.modelVersion).isEqualTo(WeightedCompatibilityScoring.default().version)
        assertThat(learned.calls).isZero()
    }

    @Test
    fun `파일이 없으면 가중치가 켜져 있어도 지금처럼 추천한다`() {
        val table = product("T1", TABLES)
        products.save(table, product("C1", CHAIRS))

        val result = useCaseWithLearned(6.0).recommend(RecommendCommand(table.id))

        assertThat(result.itemsOf(CHAIRS)).hasSize(1)
        assertThat(result.modelVersion).doesNotContain("+")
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
