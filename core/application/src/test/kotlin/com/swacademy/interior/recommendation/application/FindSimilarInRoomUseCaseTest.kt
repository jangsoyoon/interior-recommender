package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.FakeImageSimilarityPort
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.FakeRoomContextPort
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarInRoomCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarInRoomUseCase
import com.swacademy.interior.recommendation.application.service.FindSimilarInRoomService
import com.swacademy.interior.recommendation.application.service.FindSimilarProductsService
import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.RoomPiece
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 사진 ↔ 내 공간 비교의 [찾아보기]: 사진 속 가구와 닮은 상품을 내 공간에 맞춰. UseCase 인터페이스 기준으로만 테스트한다. */
class FindSimilarInRoomUseCaseTest {

    private val rugs = Category("Area Rugs")
    private val beds = Category("Beds")
    private val products = FakeProductRepository()
    private val images = FakeImageSimilarityPort()
    private val rooms = FakeRoomContextPort()

    private val useCase: FindSimilarInRoomUseCase = FindSimilarInRoomService(
        rooms,
        FindSimilarProductsService(products, images, WeightedCompatibilityScoring.default()),
    )

    /**
     * 내 공간: 원목 침대. 사진 속 러그와 닮은 정도는 비슷한 러그 둘.
     * 사진 유사도는 후보 안에서 0~1로 펴지므로, 덜 닮은 러그(R-plain)를 하나 둬야 두 러그의 차이가 작게 남는다
     */
    private fun woodBedroom() {
        val metal = product("R-metal", rugs, materials = setOf("Metal"))
        val wood = product("R-wood", rugs, materials = setOf("Wood"))
        val kids = product("R-kids", rugs, materials = setOf("Wood"), audience = Audience.KIDS)
        val plain = product("R-plain", rugs, materials = setOf("Jute"))
        products.save(metal, wood, kids, plain)
        images.registerRoomSimilarity(metal, 0.80)
        images.registerRoomSimilarity(wood, 0.78)
        images.registerRoomSimilarity(kids, 0.79)
        images.registerRoomSimilarity(plain, 0.30)
        rooms.completed("bedroom", RoomContext(pieces = listOf(RoomPiece(beds, materials = setOf("Wood")))))
    }

    @Test
    fun `닮은 정도가 비슷하면 내 공간 가구와 소재가 같은 상품을 앞에 두고, 그 방에 안 맞는 상품은 거른다`() {
        woodBedroom()

        val result = useCase.find(FindSimilarInRoomCommand(RoomPiece(rugs), FloatArray(4), "bedroom", Audience.ADULT))

        assertThat(result.category).isEqualTo(rugs)
        assertThat(result.items.map { it.product.id.value }).containsExactly("R-wood", "R-metal", "R-plain")
        assertThat(result.items.first().breakdown.reasons()).anyMatch { it.startsWith(WeightedCompatibilityScoring.CURRENT_ROOM_REASON) }
    }

    @Test
    fun `내 공간 분석이 안 끝났으면 RoomNotReady 예외가 난다`() {
        rooms.pending("analyzing")

        assertThatThrownBy { useCase.find(FindSimilarInRoomCommand(RoomPiece(rugs), null, "analyzing")) }
            .isInstanceOf(RecommendationException.RoomNotReady::class.java)
    }
}
