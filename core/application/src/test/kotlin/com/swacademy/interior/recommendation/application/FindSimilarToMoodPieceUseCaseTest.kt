package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.FakeImageSimilarityPort
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.FakeRoomContextPort
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToMoodPieceCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarToMoodPieceUseCase
import com.swacademy.interior.recommendation.application.service.FindSimilarProductsService
import com.swacademy.interior.recommendation.application.service.FindSimilarToMoodPieceService
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.PieceSource
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.RoomPiece
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 결과 화면에서 추구미 가구의 + 를 눌렀을 때 뜨는 목록. UseCase 인터페이스 기준으로만 테스트한다. */
class FindSimilarToMoodPieceUseCaseTest {

    private val bookcases = Category("Bookcases")
    private val beds = Category("Beds")
    private val products = FakeProductRepository()
    private val images = FakeImageSimilarityPort()
    private val rooms = FakeRoomContextPort()

    private val useCase: FindSimilarToMoodPieceUseCase = FindSimilarToMoodPieceService(
        rooms,
        FindSimilarProductsService(products, images, WeightedCompatibilityScoring.default()),
    )

    private fun roomWithWhiteBookcaseMood() {
        val dark = product("BC-dark", bookcases, reviewCount = 500)
        val white = product("BC-white", bookcases, reviewCount = 10)
        products.save(dark, white, product("B1", beds))
        images.registerRoomSimilarity(white, 0.9)
        images.registerRoomSimilarity(dark, 0.1)
        rooms.completed(
            "room",
            RoomContext(
                pieces = listOf(
                    RoomPiece(beds),
                    RoomPiece(bookcases, source = PieceSource.MOOD, image = FloatArray(4)),
                ),
            ),
        )
    }

    @Test
    fun `추구미 사진 속 그 가구를 잘라낸 사진과 닮은 상품부터 준다`() {
        roomWithWhiteBookcaseMood()

        val result = useCase.find(FindSimilarToMoodPieceCommand("room", bookcases))

        assertThat(result.category).isEqualTo(bookcases)
        assertThat(result.items.map { it.product.id.value }).containsExactly("BC-white", "BC-dark")
    }

    /** 지금 공간: 원목 침대. 원하는 스타일 사진: 책장 */
    private fun woodRoomWithBookcaseMood(vararg similar: Pair<String, Double>, materials: Map<String, Set<String>>) {
        similar.forEach { (id, sim) ->
            val p = product(id, bookcases, materials = materials.getValue(id))
            products.save(p)
            images.registerRoomSimilarity(p, sim)
        }
        rooms.completed(
            "room",
            RoomContext(
                pieces = listOf(
                    RoomPiece(beds, materials = setOf("Wood")),
                    RoomPiece(bookcases, source = PieceSource.MOOD, image = FloatArray(4)),
                ),
            ),
        )
    }

    @Test
    fun `비슷하게 닮았으면 지금 공간 가구와 소재가 같은 상품을 앞에 두고 이유를 붙인다`() {
        woodRoomWithBookcaseMood(
            "BC-metal" to 0.80, "BC-wood" to 0.78, "BC-far" to 0.10,
            materials = mapOf("BC-metal" to setOf("Metal"), "BC-wood" to setOf("Wood"), "BC-far" to setOf("Wood")),
        )

        val result = useCase.find(FindSimilarToMoodPieceCommand("room", bookcases))

        assertThat(result.items.map { it.product.id.value }).containsExactly("BC-wood", "BC-metal", "BC-far")
        assertThat(result.items.first().breakdown.reasons())
            .anyMatch { it.startsWith(WeightedCompatibilityScoring.CURRENT_ROOM_REASON) }
        assertThat(result.items[1].breakdown.reasons())
            .noneMatch { it.startsWith(WeightedCompatibilityScoring.CURRENT_ROOM_REASON) }
    }

    @Test
    fun `지금 공간과 맞아도 닮은 정도가 크게 다르면 닮은 상품이 먼저다`() {
        woodRoomWithBookcaseMood(
            "BC-metal" to 0.90, "BC-wood" to 0.20, "BC-other" to 0.10,
            materials = mapOf("BC-metal" to setOf("Metal"), "BC-wood" to setOf("Wood"), "BC-other" to setOf("Glass")),
        )

        val result = useCase.find(FindSimilarToMoodPieceCommand("room", bookcases))

        assertThat(result.items.first().product.id.value).isEqualTo("BC-metal")
    }

    @Test
    fun `추구미 사진에 없는 품목이면 NoCandidates 예외가 난다`() {
        roomWithWhiteBookcaseMood()

        // 침대는 지금 방 사진에만 있다
        assertThatThrownBy { useCase.find(FindSimilarToMoodPieceCommand("room", beds)) }
            .isInstanceOf(RecommendationException.NoCandidates::class.java)
    }

    @Test
    fun `분석이 안 끝났으면 RoomNotReady 예외가 난다`() {
        rooms.pending("analyzing")

        assertThatThrownBy { useCase.find(FindSimilarToMoodPieceCommand("analyzing", bookcases)) }
            .isInstanceOf(RecommendationException.RoomNotReady::class.java)
    }
}
