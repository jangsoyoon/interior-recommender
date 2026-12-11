package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeImageSimilarityPort
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.brown
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.fake.white
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToProductUseCase
import com.swacademy.interior.recommendation.application.port.`in`.SimilarToProductCommand
import com.swacademy.interior.recommendation.domain.Price
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductAttributes
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RecommendationException
import org.assertj.core.api.Assertions.assertThatThrownBy
import com.swacademy.interior.recommendation.application.service.FindSimilarProductsService
import com.swacademy.interior.recommendation.domain.RoomPiece
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** 사진 속 가구와 비슷한 상품 (+ 버튼). UseCase 인터페이스 기준으로만 테스트한다. */
class FindSimilarProductsUseCaseTest {

    private val products = FakeProductRepository()
    private val images = FakeImageSimilarityPort()
    private val service = FindSimilarProductsService(products, images, WeightedCompatibilityScoring.default())
    private val useCase: FindSimilarProductsUseCase = service
    private val similarToProduct: FindSimilarToProductUseCase = service

    private val chairPiece = RoomPiece(CHAIRS, colors = setOf("Brown"))
    private val cropVector = FloatArray(4) { 0.5f }

    @Test
    fun `잘라낸 사진과 더 비슷한 의자가 앞서고 이유가 붙는다`() {
        val velvet = product("C1", CHAIRS)
        val mesh = product("C2", CHAIRS)
        products.save(velvet, mesh)
        images.registerRoomSimilarity(velvet, 0.40)
        images.registerRoomSimilarity(mesh, 0.10)

        val result = useCase.findSimilar(FindSimilarCommand(RoomPiece(CHAIRS), cropVector))

        assertThat(result.items.map { it.product.id }).containsExactly(velvet.id, mesh.id)
        assertThat(result.items.first().breakdown.reasons()).contains("사진 속 가구와 유사 1.00")
        assertThat(result.modelVersion).endsWith("+piece")
    }

    @Test
    fun `같은 품목만 찾는다`() {
        products.save(product("C1", CHAIRS), product("T1", TABLES))

        val result = useCase.findSimilar(FindSimilarCommand(chairPiece))

        assertThat(result.category).isEqualTo(CHAIRS)
        assertThat(result.items.map { it.product.category }).containsOnly(CHAIRS)
    }

    @Test
    fun `잘라낸 사진이 없으면 사진 속 가구의 색으로 찾는다`() {
        val brownChair = product("C1", CHAIRS, colors = setOf(brown))
        val whiteChair = product("C2", CHAIRS, colors = setOf(white), reviewCount = 100)
        products.save(brownChair, whiteChair)

        val result = useCase.findSimilar(FindSimilarCommand(chairPiece))

        assertThat(result.items.first().product.id).isEqualTo(brownChair.id)
        assertThat(result.items.first().breakdown.reasons()).contains("같은 색 Brown")
    }

    @Test
    fun `사진이 주인공이라 색이 같아도 사진이 덜 비슷한 의자를 앞세우지 않는다`() {
        val lookAlike = product("C1", CHAIRS, colors = setOf(white))
        val sameColor = product("C2", CHAIRS, colors = setOf(brown), reviewCount = 100)
        val other = product("C3", CHAIRS)
        products.save(lookAlike, sameColor, other)
        // 정규화하면 1.00 / 0.93 / 0. 사진 차이 0.67점 > 같은 색 0.3점 (태그는 0.1배)
        images.registerRoomSimilarity(lookAlike, 0.40)
        images.registerRoomSimilarity(sameColor, 0.38)
        images.registerRoomSimilarity(other, 0.10)

        val result = useCase.findSimilar(FindSimilarCommand(chairPiece, cropVector))

        assertThat(result.items.map { it.product.id }).startsWith(lookAlike.id, sameColor.id)
        assertThat(result.items[1].breakdown.reasons()).contains("같은 색 Brown")
    }

    @Test
    fun `limit 개까지만 보여 준다`() {
        products.save(*(1..10).map { product("C$it", CHAIRS) }.toTypedArray())

        assertThat(useCase.findSimilar(FindSimilarCommand(chairPiece, limit = 3)).items).hasSize(3)
    }

    @Test
    fun `상품과 비슷한 상품은 사진이 더 닮은 순이고 같은 품목만, 자기 자신은 빠진다`() {
        val anchor = product("C0", CHAIRS)
        val close = product("C1", CHAIRS)
        val far = product("C2", CHAIRS)
        products.save(anchor, close, far, product("T1", TABLES))
        images.register(anchor, close, 0.9)
        images.register(anchor, far, 0.2)

        val result = similarToProduct.similarTo(SimilarToProductCommand("C0"))

        assertThat(result.items.map { it.product.id }).containsExactly(close.id, far.id)
        assertThat(result.modelVersion).endsWith("+similar")
    }

    @Test
    fun `사진이 없으면 같은 색인 상품이 앞선다`() {
        val anchor = product("C0", CHAIRS, colors = setOf(brown))
        val brownChair = product("C1", CHAIRS, colors = setOf(brown))
        val whiteChair = product("C2", CHAIRS, colors = setOf(white), reviewCount = 100)
        products.save(anchor, brownChair, whiteChair)

        val result = similarToProduct.similarTo(SimilarToProductCommand("C0"))

        assertThat(result.items.first().product.id).isEqualTo(brownChair.id)
    }

    @Test
    fun `없는 상품이면 ProductNotFound`() {
        assertThatThrownBy { similarToProduct.similarTo(SimilarToProductCommand("NOPE")) }
            .isInstanceOf(RecommendationException.ProductNotFound::class.java)
    }

    @Test
    fun `사진 벡터도 속성도 없는 새 상품은 같은 품목에서 가격이 가까운 순으로 보여 준다`() {
        fun bare(id: String, krw: Int?) = Product(
            id = ProductId(id),
            name = id,
            category = TABLES,
            attributes = ProductAttributes(),
            reviewCount = 0,
            price = krw?.let { Price(it) },
        )
        products.save(bare("KR0", 80_000), bare("KR1", 300_000), bare("KR2", 90_000), bare("KR3", 50_000), bare("KR4", null))

        val result = similarToProduct.similarTo(SimilarToProductCommand("KR0", limit = 4))

        // 8만원 기준 가격 비율: 9만(×1.13) → 5만(×0.63) → 30만(×3.75) → 가격 없음
        assertThat(result.items.map { it.product.id.value }).containsExactly("KR2", "KR3", "KR1", "KR4")
        assertThat(result.modelVersion).endsWith("+similar-price")
    }
}
