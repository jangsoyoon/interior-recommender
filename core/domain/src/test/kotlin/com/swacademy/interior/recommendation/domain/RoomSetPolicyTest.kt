package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RoomSetPolicyTest {

    private val beds = Category("Beds")
    private val tables = Category("Tables")
    private val desks = Category("Desks")
    private val vases = Category("Vases")

    // Category 는 value class 라 vararg 를 쓸 수 없어서 List 로 받는다
    private fun roomWith(categories: List<Category>) = RoomContext(pieces = categories.map { RoomPiece(it) })

    @Test
    fun `사진 속 가구 중 우선순위가 가장 높은 품목이 중심이 된다`() {
        val room = roomWith(listOf(desks, beds))

        assertThat(RoomSetPolicy.centerCategoryOf(room, listOf(tables, desks, beds))).isEqualTo(beds)
    }

    @Test
    fun `우선순위 품목이 사진에 없으면 사진 속 다른 기준 품목을 쓴다`() {
        val room = roomWith(listOf(vases))

        assertThat(RoomSetPolicy.centerCategoryOf(room, listOf(vases, tables))).isEqualTo(vases)
    }

    @Test
    fun `사진에서 가구를 못 찾으면 카탈로그에서 우선순위가 가장 높은 품목을 쓴다`() {
        assertThat(RoomSetPolicy.centerCategoryOf(RoomContext(), listOf(desks, tables))).isEqualTo(tables)
    }

    @Test
    fun `기준 품목이 하나도 없으면 고를 수 없다`() {
        assertThat(RoomSetPolicy.centerCategoryOf(roomWith(listOf(beds)), emptyList())).isNull()
    }

    @Test
    fun `고른 중심 가구와 먼저 사는 짝부터, 나머지는 받은 순서대로 놓는다`() {
        val curtains = Category("Curtains")
        val nightstands = Category("Nightstands")

        assertThat(RoomSetPolicy.orderAround(beds, listOf(curtains, nightstands, beds))).containsExactly(nightstands, curtains)
        assertThat(RoomSetPolicy.orderAround(Category("Bookcases"), listOf(curtains, beds))).containsExactly(curtains, beds)
    }

    // ── 세트 구성 ──

    private class Piece(val name: String, val scope: String, val score: Double) {
        val category = Category(name)
    }

    private fun compose(pieces: List<Piece>, size: Int = 6, wanted: List<String>? = null, center: Category = Category("Other")) =
        RoomSetPolicy.composeSet(pieces, center, size, wanted?.map(::Category), { it.category }, { it.scope }, { it.score })

    private val nightstand = Piece("Nightstands", "bedroom_furniture", 20.0)
    private val dresser = Piece("Dressers", "bedroom_furniture", 25.0)
    private val comforter = Piece("Comforter Sets", "bedding", 18.0)
    private val duvet = Piece("Duvet Cover Sets", "bedding", 19.0)
    private val throws = Piece("Throws", "bedding", 30.0)
    private val rug = Piece("Area Rugs", "decor", 12.0)
    private val mirror = Piece("Wall Mirrors", "decor", 15.0)
    private val vase = Piece("Vases", "decor", 9.0)

    @Test
    fun `가구를 먼저, 침구는 하나만, 남는 칸은 소품으로 채운다`() {
        val result = compose(listOf(nightstand, comforter, rug, dresser, duvet, throws, mirror, vase), size = 6)

        assertThat(result.pieces.map { it.name })
            .containsExactly("Dressers", "Nightstands", "Throws", "Wall Mirrors", "Area Rugs")
        assertThat(result.more.map { it.name }).containsExactly("Comforter Sets", "Duvet Cover Sets", "Vases")
    }

    private val vanity = Piece("Vanities", "bedroom_furniture", 40.0)
    private val bench = Piece("Benches", "bedroom_furniture", 35.0)

    @Test
    fun `침대 세트는 점수와 상관없이 협탁, 서랍장, 화장대 순으로 넣고 우선순위에 없는 가구는 점수 순으로 뒤에 붙인다`() {
        val result = compose(listOf(bench, vanity, dresser, nightstand), size = 6, center = beds)

        assertThat(result.pieces.map { it.name }).containsExactly("Nightstands", "Dressers", "Vanities", "Benches")
    }

    @Test
    fun `이불과 이불 커버는 점수가 높은 하나만 세트 후보가 된다`() {
        val result = compose(listOf(comforter, duvet, rug), size = 6)

        assertThat(result.pieces.map { it.name }).containsExactly("Duvet Cover Sets", "Area Rugs")
        assertThat(result.more.map { it.name }).containsExactly("Comforter Sets")
    }

    @Test
    fun `품목을 직접 고르면 크기와 대체 묶음 규칙 없이 그 순서대로 넣는다`() {
        val result = compose(listOf(nightstand, comforter, duvet, rug), size = 2, wanted = listOf("Area Rugs", "Comforter Sets", "Duvet Cover Sets"))

        assertThat(result.pieces.map { it.name }).containsExactly("Area Rugs", "Comforter Sets", "Duvet Cover Sets")
        assertThat(result.more.map { it.name }).containsExactly("Nightstands")
    }
}

class RoomContextMoodTest {

    private val beds = Category("Beds")
    private val rugs = Category("Area Rugs")
    private val roomBed = RoomPiece(beds, materials = setOf("Metal"))
    private val moodBed = RoomPiece(beds, materials = setOf("Wood"), source = PieceSource.MOOD)
    private val moodRug = RoomPiece(rugs, source = PieceSource.MOOD)
    private val room = RoomContext(styles = setOf("Modern"), pieces = listOf(roomBed, moodBed, moodRug))

    @Test
    fun `고르지 않으면 지금 방의 가구만 따른다`() {
        val following = room.followingMoodFor(emptySet())

        assertThat(following.pieces).containsExactly(roomBed)
        assertThat(following.styles).containsExactly("Modern")
    }

    @Test
    fun `고른 품목은 추구미 사진의 가구를 따른다`() {
        val following = room.followingMoodFor(setOf(beds, rugs))

        assertThat(following.pieces).containsExactly(moodBed, moodRug)
        assertThat(following.pieceOf(beds)).isSameAs(moodBed)
    }

    @Test
    fun `추구미 사진 속 가구 품목을 사진 순서대로 알려 준다`() {
        assertThat(room.moodCategories()).containsExactly(beds, rugs)
    }

    @Test
    fun `분석 결과의 source 값을 읽는다`() {
        assertThat(PieceSource.of("mood")).isEqualTo(PieceSource.MOOD)
        assertThat(PieceSource.of("room")).isEqualTo(PieceSource.ROOM)
        assertThat(PieceSource.of(null)).isEqualTo(PieceSource.ROOM)
    }
}
