package com.swacademy.interior.recommendation.application

import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeComplementCategoryRepository
import com.swacademy.interior.recommendation.application.fake.FakeImageSimilarityPort
import com.swacademy.interior.recommendation.application.fake.FakeMemberLikesPort
import com.swacademy.interior.recommendation.application.fake.FakePersonalTastePort
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.FakeRoomContextPort
import com.swacademy.interior.recommendation.application.fake.TABLES
import com.swacademy.interior.recommendation.application.fake.product
import com.swacademy.interior.recommendation.application.fake.white
import com.swacademy.interior.recommendation.application.fake.brown
import com.swacademy.interior.recommendation.application.port.`in`.RecommendRoomSetCommand
import com.swacademy.interior.recommendation.application.port.`in`.RecommendRoomSetUseCase
import com.swacademy.interior.recommendation.application.service.FindSimilarProductsService
import com.swacademy.interior.recommendation.application.service.RecommendCompatibleItemsService
import com.swacademy.interior.recommendation.application.service.RecommendForRoomService
import com.swacademy.interior.recommendation.application.service.RoomSetService
import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.PieceSource
import com.swacademy.interior.recommendation.domain.PriceTier
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.RecommendationException
import com.swacademy.interior.recommendation.domain.RoomContext
import com.swacademy.interior.recommendation.domain.RoomPiece
import com.swacademy.interior.recommendation.domain.ScoreKind
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 사진 한 장으로 한 세트. UseCase 인터페이스 기준으로만 테스트한다. */
class RecommendRoomSetUseCaseTest {

    private val beds = Category("Beds")
    private val nightstands = Category("Nightstands")
    private val dressers = Category("Dressers")
    private val comforters = Category("Comforter Sets")
    private val duvets = Category("Duvet Cover Sets")
    private val rugs = Category("Area Rugs")

    private val products = FakeProductRepository()
    private val complements = FakeComplementCategoryRepository(mapOf(TABLES to listOf(CHAIRS), beds to listOf(nightstands)))
    private val images = FakeImageSimilarityPort()
    private val rooms = FakeRoomContextPort()
    private val likes = FakeMemberLikesPort()
    private val taste = FakePersonalTastePort()
    private val scoring = WeightedCompatibilityScoring.default()

    private val useCase: RecommendRoomSetUseCase = RoomSetService(
        rooms,
        complements,
        RecommendForRoomService(products, rooms, images, scoring, likes, taste),
        RecommendCompatibleItemsService(products, complements, images, rooms, scoring, likes, taste),
        FindSimilarProductsService(products, images, scoring),
        products,
    )

    /** 팜하우스 다이닝 사진. 팜하우스 식탁(PREMIUM)이 중심이 되고, 의자는 사진이 더 비슷한 싼 의자와 같은 가격대 의자가 있다 */
    private fun farmhouseDining() {
        val farmhouseTable = product("T1", TABLES, styles = setOf("Farmhouse"), priceTier = PriceTier.PREMIUM)
        val modernTable = product("T2", TABLES, styles = setOf("Modern"))
        val cheapChair = product("C1", CHAIRS, styles = setOf("Farmhouse"), priceTier = PriceTier.BUDGET)
        val samePriceChair = product("C2", CHAIRS, styles = setOf("Farmhouse"), priceTier = PriceTier.PREMIUM)
        products.save(farmhouseTable, modernTable, cheapChair, samePriceChair)
        images.register(farmhouseTable, cheapChair, 0.9)
        images.register(farmhouseTable, samePriceChair, 0.1)
        rooms.completed("room-1", RoomContext(styles = setOf("Farmhouse"), pieces = listOf(RoomPiece(TABLES))))
    }

    @Test
    fun `공간에 가장 어울리는 식탁을 중심으로, 품목마다 하나씩 붙인 세트를 준다`() {
        farmhouseDining()

        val set = useCase.recommend(RecommendRoomSetCommand("room-1"))

        assertThat(set.center.product.id.value).isEqualTo("T1")
        assertThat(set.centerAlternatives.map { it.product.id.value }).containsExactly("T2")
        assertThat(set.anyPrice.map { it.category }).containsExactly(CHAIRS)
        assertThat(set.size()).isEqualTo(2)
    }

    @Test
    fun `가격 무관 세트와 중심 가구와 같은 가격대 세트를 따로 준다`() {
        farmhouseDining()

        val set = useCase.recommend(RecommendRoomSetCommand("room-1"))

        assertThat(set.offersSamePrice()).isTrue()
        // 사진이 더 비슷한 싼 의자가 가격 무관 세트에, 같은 가격대 세트에는 같은 PREMIUM 의자가 들어간다
        assertThat(set.anyPrice.single().pick.product.id.value).isEqualTo("C1")
        assertThat(set.anyPrice.single().alternatives.map { it.product.id.value }).containsExactly("C2")
        assertThat(set.samePrice.single().pick.product.id.value).isEqualTo("C2")
        assertThat(set.samePriceUsesOtherCenter()).isFalse()
    }

    @Test
    fun `중심 가구에 가격이 없으면 가격이 있는 가구 중 가장 어울리는 것을 같은 가격대 세트의 중심으로 쓴다`() {
        val unpricedBed = product("B1", beds, styles = setOf("Minimalist"), reviewCount = 100)
        val pricedBed = product("B2", beds, styles = setOf("Minimalist"), reviewCount = 50, priceTier = PriceTier.PREMIUM)
        val cheapNightstand = product("N1", nightstands, styles = setOf("Minimalist"), priceTier = PriceTier.BUDGET)
        val premiumNightstand = product("N2", nightstands, styles = setOf("Minimalist"), priceTier = PriceTier.PREMIUM)
        products.save(unpricedBed, pricedBed, cheapNightstand, premiumNightstand)
        images.registerRoomSimilarity(unpricedBed, 0.9)
        images.registerRoomSimilarity(pricedBed, 0.8)
        rooms.completed("room-3", RoomContext(styles = setOf("Minimalist"), imageEmbedding = FloatArray(4), pieces = listOf(RoomPiece(beds))))

        val set = useCase.recommend(RecommendRoomSetCommand("room-3"))

        assertThat(set.center.product.id.value).isEqualTo("B1")
        assertThat(set.samePriceCenter!!.product.id.value).isEqualTo("B2")
        assertThat(set.samePriceUsesOtherCenter()).isTrue()
        assertThat(set.samePrice.single().pick.product.id.value).isEqualTo("N2")
    }

    @Test
    fun `중심 품목을 정하지 않으면 사진 속 가구로 고른다`() {
        farmhouseDining()
        products.save(product("B1", beds), product("N1", nightstands))

        val set = useCase.recommend(RecommendRoomSetCommand("room-1"))

        // 침대가 우선순위는 높지만 사진에는 식탁만 있다
        assertThat(set.center.product.category).isEqualTo(TABLES)
    }

    @Test
    fun `중심 품목을 정하면 그 품목으로 세트를 만든다`() {
        farmhouseDining()
        products.save(product("B1", beds), product("N1", nightstands))

        val set = useCase.recommend(RecommendRoomSetCommand("room-1", centerCategory = beds))

        assertThat(set.center.product.id.value).isEqualTo("B1")
        assertThat(set.anyPrice.single().pick.product.id.value).isEqualTo("N1")
        assertThat(set.offersSamePrice()).isFalse()
        assertThat(set.samePrice).isEmpty()
    }

    @Test
    fun `세트 크기를 넘는 품목은 더 보기로 넘기고, 같은 가격대 세트도 같은 품목으로 맞춘다`() {
        val bedroom = mapOf(beds to listOf(nightstands, dressers, comforters, duvets, rugs))
        val useCase: RecommendRoomSetUseCase = RoomSetService(
            rooms,
            FakeComplementCategoryRepository(bedroom),
            RecommendForRoomService(products, rooms, images, scoring, likes, taste),
            RecommendCompatibleItemsService(products, FakeComplementCategoryRepository(bedroom), images, rooms, scoring, likes, taste),
            FindSimilarProductsService(products, images, scoring),
        products,
        )
        val premium = PriceTier.PREMIUM
        products.save(
            product("B1", beds, scope = "bedroom_furniture", priceTier = premium),
            product("N1", nightstands, scope = "bedroom_furniture", priceTier = premium),
            product("D1", dressers, scope = "bedroom_furniture", priceTier = premium),
            product("CS1", comforters, scope = "bedding", priceTier = premium),
            product("DC1", duvets, scope = "bedding", priceTier = premium),
            product("R1", rugs, scope = "decor", priceTier = premium),
        )
        rooms.completed("room-4", RoomContext(pieces = listOf(RoomPiece(beds))))

        val set = useCase.recommend(RecommendRoomSetCommand("room-4", size = 4))

        // 가구 둘 + 침구 하나 = 3칸 (중심 침대 포함 4)
        assertThat(set.anyPrice.map { it.category }).hasSize(3).contains(nightstands, dressers)
        assertThat(set.anyPrice.count { it.category == comforters || it.category == duvets }).isEqualTo(1)
        assertThat(set.more.map { it.category }).contains(rugs)
        assertThat(set.samePrice.map { it.category }).containsExactlyElementsOf(set.anyPrice.map { it.category })
    }

    private val curtains = Category("Curtains")
    private val bookcases = Category("Bookcases")

    /**
     * 지금 방은 식탁 하나. 추구미 사진에는 침대·커튼·책장이 있다.
     * 품목 짝 목록: 침대 → 협탁·러그 (커튼·책장은 없다). 세트는 짝 목록과 상관없이 추구미 속 가구로만 만든다.
     * 추구미 커튼을 잘라낸 사진과는 리뷰가 적은 시어 커튼이 훨씬 비슷하다. 추구미 책장은 흰색 (잘라낸 사진은 없다)
     */
    private fun diningRoomWithBedroomMood(): RecommendRoomSetUseCase {
        val pairs = mapOf(TABLES to listOf(CHAIRS), beds to listOf(nightstands, rugs))
        val plain = product("CU-plain", curtains, reviewCount = 500)
        val sheer = product("CU-sheer", curtains, reviewCount = 10)
        products.save(
            product("T1", TABLES), product("C1", CHAIRS),
            product("B1", beds), product("N1", nightstands), product("R1", rugs),
            plain, sheer,
            product("BC-dark", bookcases, styles = setOf("Industrial"), colors = setOf(brown), reviewCount = 500),
            product("BC-white", bookcases, colors = setOf(white), reviewCount = 10),
        )
        images.registerRoomSimilarity(sheer, 0.95)
        images.registerRoomSimilarity(plain, 0.10)
        rooms.completed(
            "room-mood",
            RoomContext(
                pieces = listOf(
                    RoomPiece(TABLES),
                    RoomPiece(beds, source = PieceSource.MOOD),
                    RoomPiece(curtains, source = PieceSource.MOOD, image = FloatArray(4)),
                    RoomPiece(bookcases, colors = setOf("White"), source = PieceSource.MOOD),
                ),
            ),
        )
        return RoomSetService(
            rooms,
            FakeComplementCategoryRepository(pairs),
            RecommendForRoomService(products, rooms, images, scoring, likes, taste),
            RecommendCompatibleItemsService(products, FakeComplementCategoryRepository(pairs), images, rooms, scoring, likes, taste),
            FindSimilarProductsService(products, images, scoring),
        products,
        )
    }

    @Test
    fun `추구미 사진이 있으면 고르지 않아도 추구미 속 가구들로만 세트를 만든다`() {
        val useCase = diningRoomWithBedroomMood()

        val set = useCase.recommend(RecommendRoomSetCommand("room-mood"))

        // 침대가 우선순위가 가장 높아 중심. 나머지는 추구미 사진 속 순서대로, 짝 목록의 협탁·러그는 넣지 않는다
        assertThat(set.center.product.id.value).isEqualTo("B1")
        assertThat(set.anyPrice.map { it.category }).containsExactly(curtains, bookcases)
        assertThat(set.more).isEmpty()
    }

    @Test
    fun `고른 가구만으로 세트를 만든다`() {
        val useCase = diningRoomWithBedroomMood()

        val set = useCase.recommend(RecommendRoomSetCommand("room-mood", fromMood = setOf(bookcases, beds)))

        assertThat(set.center.product.category).isEqualTo(beds)
        assertThat(set.anyPrice.map { it.category }).containsExactly(bookcases)
        assertThat(set.more).isEmpty()
    }

    @Test
    fun `세트 속 가구는 추구미 사진 속 그 가구를 잘라낸 사진과 닮은 것이 앞선다`() {
        val useCase = diningRoomWithBedroomMood()

        val set = useCase.recommend(RecommendRoomSetCommand("room-mood", fromMood = setOf(beds, curtains)))

        val curtain = set.anyPrice.single()
        assertThat(curtain.pick.product.id.value).isEqualTo("CU-sheer")
        assertThat(curtain.pick.breakdown.pointsOf(ScoreKind.IMAGE)).isPositive()
        assertThat(curtain.alternatives.map { it.product.id.value }).containsExactly("CU-plain")
    }

    @Test
    fun `잘라낸 사진이 없으면 추구미 가구의 색으로 고른다`() {
        val useCase = diningRoomWithBedroomMood()

        val set = useCase.recommend(RecommendRoomSetCommand("room-mood", fromMood = setOf(beds, bookcases)))

        // 리뷰가 많은 진한 인더스트리얼 책장이 아니라 추구미 책장처럼 흰 책장
        assertThat(set.anyPrice.single().pick.product.id.value).isEqualTo("BC-white")
    }

    @Test
    fun `하나만 고르면 추구미 사진 속 그 가구와 비슷한 상품 하나가 세트다`() {
        val useCase = diningRoomWithBedroomMood()

        val set = useCase.recommend(RecommendRoomSetCommand("room-mood", fromMood = setOf(curtains)))

        assertThat(set.center.product.id.value).isEqualTo("CU-sheer")
        assertThat(set.centerAlternatives.map { it.product.id.value }).containsExactly("CU-plain")
        assertThat(set.anyPrice).isEmpty()
    }

    @Test
    fun `추구미 사진이 없으면 지금 방 가구를 중심으로 품목 짝 목록대로 붙인다`() {
        farmhouseDining()

        val set = useCase.recommend(RecommendRoomSetCommand("room-1"))

        assertThat(set.center.product.category).isEqualTo(TABLES)
        assertThat(set.anyPrice.map { it.category }).containsExactly(CHAIRS)
    }

    @Test
    fun `추구미 가구에서 고른 상품을 중심으로, 나머지 추구미 속 가구를 붙인다`() {
        val useCase = diningRoomWithBedroomMood()

        val set = useCase.recommend(RecommendRoomSetCommand("room-mood", centerProductId = ProductId("BC-dark")))

        assertThat(set.center.product.id.value).isEqualTo("BC-dark")
        // 책장은 중심이라 빠지고 침대·커튼 (책장에는 정해진 짝 순서가 없어 추구미 사진 속 순서)
        assertThat(set.anyPrice.map { it.category }).containsExactly(beds, curtains)
        assertThat(set.centerAlternatives.map { it.product.id.value }).containsExactly("BC-white")
    }

    @Test
    fun `고른 중심 상품이 침대면 짝 순서(협탁 먼저)대로 나머지를 놓는다`() {
        val useCase = diningRoomWithBedroomMood()
        rooms.completed(
            "room-mood-2",
            RoomContext(
                pieces = listOf(
                    RoomPiece(curtains, source = PieceSource.MOOD, image = FloatArray(4)),
                    RoomPiece(nightstands, source = PieceSource.MOOD),
                    RoomPiece(beds, source = PieceSource.MOOD),
                ),
            ),
        )

        val set = useCase.recommend(RecommendRoomSetCommand("room-mood-2", centerProductId = ProductId("B1")))

        assertThat(set.center.product.id.value).isEqualTo("B1")
        assertThat(set.anyPrice.map { it.category }).containsExactly(nightstands, curtains)
    }

    @Test
    fun `추구미 사진이 없으면 고른 상품을 중심으로 품목 짝 목록대로 붙인다`() {
        farmhouseDining()

        val set = useCase.recommend(RecommendRoomSetCommand("room-1", centerProductId = ProductId("T2")))

        assertThat(set.center.product.id.value).isEqualTo("T2")
        assertThat(set.centerAlternatives.map { it.product.id.value }).containsExactly("T1")
        assertThat(set.anyPrice.map { it.category }).containsExactly(CHAIRS)
    }

    @Test
    fun `없는 상품을 중심으로 고르면 ProductNotFound 예외가 난다`() {
        farmhouseDining()

        assertThatThrownBy { useCase.recommend(RecommendRoomSetCommand("room-1", centerProductId = ProductId("NOPE"))) }
            .isInstanceOf(RecommendationException.ProductNotFound::class.java)
    }

    /** 침실 사진. 어른용 협탁과, 점수는 같고 리뷰가 더 많은 아기방 협탁이 있다 */
    private fun bedroomWithNurseryNightstand() {
        products.save(
            product("B1", beds),
            product("N-adult", nightstands, reviewCount = 10),
            product("N-baby", nightstands, reviewCount = 100, audience = Audience.BABY),
        )
        rooms.completed("room-5", RoomContext(pieces = listOf(RoomPiece(beds))))
    }

    @Test
    fun `어른 방 세트에는 아기방 상품이 들어가지 않는다`() {
        bedroomWithNurseryNightstand()

        val set = useCase.recommend(RecommendRoomSetCommand("room-5"))

        assertThat(set.anyPrice.single().pick.product.id.value).isEqualTo("N-adult")
        assertThat(set.anyPrice.single().alternatives).isEmpty()
    }

    @Test
    fun `아기 방 세트에는 아기방 상품이 앞선다`() {
        bedroomWithNurseryNightstand()

        val set = useCase.recommend(RecommendRoomSetCommand("room-5", roomFor = Audience.BABY))

        assertThat(set.anyPrice.single().pick.product.id.value).isEqualTo("N-baby")
        assertThat(set.anyPrice.single().pick.breakdown.reasons()).contains("아기 방용")
    }

    @Test
    fun `중심 품목에 상품이 없으면 NoCandidates 예외가 난다`() {
        farmhouseDining()

        assertThatThrownBy { useCase.recommend(RecommendRoomSetCommand("room-1", centerCategory = beds)) }
            .isInstanceOf(RecommendationException.NoCandidates::class.java)
    }

    @Test
    fun `공간 분석이 아직 안 끝났으면 RoomNotReady 예외가 난다`() {
        rooms.pending("room-2")

        assertThatThrownBy { useCase.recommend(RecommendRoomSetCommand("room-2")) }
            .isInstanceOf(RecommendationException.RoomNotReady::class.java)
    }
}
