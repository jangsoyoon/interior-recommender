package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeImageSimilarityPort
import com.swacademy.interior.recommendation.application.fake.FakeMemberLikesPort
import com.swacademy.interior.recommendation.application.fake.FakePersonalTastePort
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.brown
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.fake.white
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarProductsUseCase
import com.swacademy.interior.recommendation.application.service.FindSimilarProductsService
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.RoomPiece
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** 사진 속 가구와 비슷한 상품 (+ 버튼). UseCase 인터페이스 기준으로만 테스트한다. */
class FindSimilarProductsUseCaseTest {

    private val products = FakeProductRepository()
    private val images = FakeImageSimilarityPort()
    private val likes = FakeMemberLikesPort()
    private val taste = FakePersonalTastePort()
    private val useCase: FindSimilarProductsUseCase =
        FindSimilarProductsService(products, images, WeightedCompatibilityScoring.default(), likes, taste)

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
    fun `로그인한 회원은 비슷한 정도가 같으면 취향에 맞는 의자가 앞선다`() {
        val popular = product("C1", CHAIRS, reviewCount = 100)
        val liked = product("C2", CHAIRS, reviewCount = 90)
        products.save(popular, liked)
        val saved = product("P1", Category("Dinnerware"))
        taste.load("spike-r1", mapOf(saved to 1.0, popular to 0.0, liked to 1.0))
        likes.liked("member-1", saved)

        val anonymous = useCase.findSimilar(FindSimilarCommand(RoomPiece(CHAIRS)))
        val member = useCase.findSimilar(FindSimilarCommand(RoomPiece(CHAIRS), memberId = "member-1"))

        assertThat(anonymous.items.map { it.product.id }).containsExactly(popular.id, liked.id)
        assertThat(member.items.map { it.product.id }).containsExactly(liked.id, popular.id)
        assertThat(member.modelVersion).endsWith("+piece+taste-spike-r1")
    }

    @Test
    fun `limit 개까지만 보여 준다`() {
        products.save(*(1..10).map { product("C$it", CHAIRS) }.toTypedArray())

        assertThat(useCase.findSimilar(FindSimilarCommand(chairPiece, limit = 3)).items).hasSize(3)
    }
}
