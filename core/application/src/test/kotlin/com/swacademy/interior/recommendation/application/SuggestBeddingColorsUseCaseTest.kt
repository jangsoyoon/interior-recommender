package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.FakeImageSimilarityPort
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.FakeRoomContextPort
import com.swacademy.interior.recommendation.application.fake.brown
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.fake.white
import com.swacademy.interior.recommendation.application.port.`in`.SuggestBeddingColorsCommand
import com.swacademy.interior.recommendation.application.port.`in`.SuggestBeddingColorsUseCase
import com.swacademy.interior.recommendation.application.service.SuggestBeddingColorsService
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.Color
import com.swacademy.interior.recommendation.domain.PaletteRole
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 이불 색 추천. UseCase 인터페이스 기준으로만 테스트한다. */
class SuggestBeddingColorsUseCaseTest {

    private val comforters = Category("Comforter Sets")
    private val duvets = Category("Duvet Cover Sets")
    private val beige = Color("Beige")
    private val green = Color("Green")

    private val products = FakeProductRepository()
    private val rooms = FakeRoomContextPort()
    private val images = FakeImageSimilarityPort()
    private val useCase: SuggestBeddingColorsUseCase =
        SuggestBeddingColorsService(products, rooms, images, WeightedCompatibilityScoring.default())

    private fun command(limit: Int = 4) = SuggestBeddingColorsCommand("room-1", listOf(comforters, duvets), limit)

    @Test
    fun `제안한 색마다 그 색의 침구를 품목 구분 없이 모아 추천한다`() {
        val whiteComforter = product("W1", comforters, colors = setOf(white))
        val whiteDuvet = product("W2", duvets, colors = setOf(white))
        val beigeDuvet = product("B1", duvets, colors = setOf(beige))
        val greenComforter = product("G1", comforters, colors = setOf(green))
        products.save(whiteComforter, whiteDuvet, beigeDuvet, greenComforter)
        rooms.completed("room-1", RoomContext(colors = setOf("White", "Brown")))

        val result = useCase.suggest(command())

        assertThat(result.picks.map { it.suggestion.role to it.suggestion.color }).containsExactly(
            PaletteRole.TONAL to "White", PaletteRole.SOFT_CONTRAST to "Beige", PaletteRole.ACCENT to "Green",
        )
        assertThat(result.picks[0].items.map { it.product.id }).containsExactlyInAnyOrder(whiteComforter.id, whiteDuvet.id)
        assertThat(result.picks[1].items.map { it.product.id }).containsExactly(beigeDuvet.id)
        assertThat(result.picks[2].items.map { it.product.id }).containsExactly(greenComforter.id)
    }

    @Test
    fun `단색 상품이 투톤 상품보다 앞선다`() {
        val twoTone = product("T1", comforters, colors = setOf(white, brown), reviewCount = 100)
        val solid = product("S1", comforters, colors = setOf(white), reviewCount = 1)
        products.save(twoTone, solid)
        rooms.completed("room-1", RoomContext(colors = setOf("White", "Brown")))

        val whitePick = useCase.suggest(command()).picks.first { it.suggestion.color == "White" }

        assertThat(whitePick.items.map { it.product.id }).containsExactly(solid.id, twoTone.id)
    }

    @Test
    fun `색마다 개수를 제한한다`() {
        products.save(*(1..10).map { product("W$it", comforters, colors = setOf(white)) }.toTypedArray())
        rooms.completed("room-1", RoomContext(colors = setOf("White")))

        assertThat(useCase.suggest(command(limit = 3)).picks.first().items).hasSize(3)
    }

    @Test
    fun `그 색의 상품이 없으면 색 제안만 하고 상품은 비어 있다`() {
        rooms.completed("room-1", RoomContext(colors = setOf("White", "Brown")))

        val result = useCase.suggest(command())

        assertThat(result.picks).isNotEmpty()
        assertThat(result.picks.flatMap { it.items }).isEmpty()
    }

    @Test
    fun `공간 분석이 아직 안 끝났으면 RoomNotReady 예외가 난다`() {
        rooms.pending("room-1")

        assertThatThrownBy { useCase.suggest(command()) }
            .isInstanceOf(RecommendationException.RoomNotReady::class.java)
    }
}
