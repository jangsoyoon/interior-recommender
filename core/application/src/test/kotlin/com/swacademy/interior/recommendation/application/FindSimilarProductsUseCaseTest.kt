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
import com.swacademy.interior.recommendation.application.service.FindSimilarProductsService
import com.swacademy.interior.recommendation.domain.RoomPiece
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** 사진 속 가구와 비슷한 상품 (+ 버튼). UseCase 인터페이스 기준으로만 테스트한다. */
class FindSimilarProductsUseCaseTest {

    private val products = FakeProductRepository()
    private val images = FakeImageSimilarityPort()
    private val useCase: FindSimilarProductsUseCase =
        FindSimilarProductsService(products, images, WeightedCompatibilityScoring.default())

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
}
