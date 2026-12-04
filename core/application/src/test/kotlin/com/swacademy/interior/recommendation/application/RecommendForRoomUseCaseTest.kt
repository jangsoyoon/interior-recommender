package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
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
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendForRoomUseCase
import com.swacademy.interior.recommendation.application.service.RecommendForRoomService
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 사진으로 시작하는 흐름의 첫 단계. UseCase 인터페이스 기준으로만 테스트한다. */
class RecommendForRoomUseCaseTest {

    private val products = FakeProductRepository()
    private val rooms = FakeRoomContextPort()
    private val images = FakeImageSimilarityPort()
    private val likes = FakeMemberLikesPort()
    private val taste = FakePersonalTastePort()
    private val useCase: RecommendForRoomUseCase =
        RecommendForRoomService(products, rooms, images, WeightedCompatibilityScoring.default(), likes, taste)

    @Test
    fun `저장한 상품이 있는 회원에게는 공간 점수가 같은 식탁 중 취향에 맞는 것이 앞선다`() {
        val popular = product("T1", TABLES, styles = setOf("Farmhouse"), reviewCount = 100)
        val liked = product("T2", TABLES, styles = setOf("Farmhouse"), reviewCount = 90)
        products.save(popular, liked)
        rooms.completed("room-1", RoomContext(styles = setOf("Farmhouse")))
        val saved = product("P1", Category("Dinnerware"))
        taste.load("spike-v3", mapOf(saved to 1.0, popular to 0.0, liked to 1.0))
        likes.liked("member-1", saved)

        val anonymous = useCase.recommend(RecommendForRoomCommand("room-1", TABLES))
        val member = useCase.recommend(RecommendForRoomCommand("room-1", TABLES, memberId = "member-1"))

        assertThat(anonymous.items.map { it.product.id }).containsExactly(popular.id, liked.id)
        assertThat(member.items.map { it.product.id }).containsExactly(liked.id, popular.id)
        assertThat(member.modelVersion).endsWith("+taste-spike-v3")
    }

    @Test
    fun `공간 스타일과 색에 맞는 식탁이 앞선다`() {
        val farmhouseWhite = product("T1", TABLES, styles = setOf("Farmhouse"), colors = setOf(white))
        val traditionalBrown = product("T2", TABLES, styles = setOf("Traditional"), colors = setOf(brown))
        val modernBlack = product("T3", TABLES, styles = setOf("Modern"), colors = setOf(black))
        products.save(farmhouseWhite, traditionalBrown, modernBlack)
        rooms.completed("room-1", RoomContext(styles = setOf("Farmhouse"), colors = setOf("White", "Brown")))

        val result = useCase.recommend(RecommendForRoomCommand("room-1", TABLES))

        assertThat(result.items.map { it.product.id }).containsExactly(farmhouseWhite.id, traditionalBrown.id, modernBlack.id)
        assertThat(result.items.first().breakdown.reasons()).contains("공간 스타일 Farmhouse", "공간 색상 White")
        assertThat(result.modelVersion).isEqualTo(WeightedCompatibilityScoring.default().version)
    }

    @Test
    fun `공간 사진 벡터가 있으면 사진과 더 비슷한 식탁이 앞선다`() {
        val similar = product("T1", TABLES)
        val different = product("T2", TABLES)
        products.save(similar, different)
        images.registerRoomSimilarity(similar, 0.30)
        images.registerRoomSimilarity(different, 0.10)
        rooms.completed("room-1", RoomContext(imageEmbedding = FloatArray(4) { 0.5f }))

        val result = useCase.recommend(RecommendForRoomCommand("room-1", TABLES))

        assertThat(result.items.first().product.id).isEqualTo(similar.id)
        assertThat(result.items.first().breakdown.reasons()).contains("공간 사진과 유사 1.00")
    }

    @Test
    fun `같은 브랜드는 한 줄에 최대 2개까지 보여 준다`() {
        // 같은 브랜드 4개가 점수가 가장 높아도, 3번째부터는 다른 브랜드가 먼저 들어온다
        val sameBrand = (1..4).map { product("A$it", CHAIRS, styles = setOf("Farmhouse"), brand = "East West") }
        val others = (1..2).map { product("B$it", CHAIRS, styles = setOf("Modern"), brand = "Other$it") }
        products.save(*(sameBrand + others).toTypedArray())
        rooms.completed("room-1", RoomContext(styles = setOf("Farmhouse")))

        val result = useCase.recommend(RecommendForRoomCommand("room-1", CHAIRS, limit = 4))

        val brands = result.items.map { it.product.attributes.brand }
        assertThat(brands.count { it == "East West" }).isEqualTo(2)
        assertThat(brands).contains("Other1", "Other2")
    }

    @Test
    fun `다른 브랜드가 모자라면 같은 브랜드로 채운다`() {
        products.save(*(1..4).map { product("A$it", CHAIRS, brand = "East West") }.toTypedArray())
        rooms.completed("room-1", RoomContext(styles = setOf("Traditional")))

        assertThat(useCase.recommend(RecommendForRoomCommand("room-1", CHAIRS, limit = 3)).items).hasSize(3)
    }

    @Test
    fun `개수를 제한한다`() {
        products.save(*(1..10).map { product("T$it", TABLES) }.toTypedArray())
        rooms.completed("room-1", RoomContext(styles = setOf("Traditional")))

        assertThat(useCase.recommend(RecommendForRoomCommand("room-1", TABLES, limit = 3)).items).hasSize(3)
    }

    @Test
    fun `공간 분석이 아직 안 끝났으면 RoomNotReady 예외가 난다`() {
        rooms.pending("room-2")

        assertThatThrownBy { useCase.recommend(RecommendForRoomCommand("room-2", TABLES)) }
            .isInstanceOf(RecommendationException.RoomNotReady::class.java)
    }
}
