package com.swacademy.interior.board

import com.swacademy.interior.analysis.application.port.`in`.EditMySpaceCommand
import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.MySpaceUseCase
import com.swacademy.interior.analysis.application.port.`in`.SaveMySpaceCommand
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.analysis.domain.RoomProfile
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.analysis.domain.TasteAspect
import com.swacademy.interior.board.application.port.`in`.ComparePhotoCommand
import com.swacademy.interior.board.application.port.`in`.CompareTasteUseCase
import com.swacademy.interior.board.application.port.`in`.TasteComparison
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.application.service.CompareTasteService
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.BoardPhotoKind
import com.swacademy.interior.board.domain.Visibility
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.data.domain.Limit

/** 마음에 드는 사진 ↔ 내 공간 비교. UseCase 인터페이스 기준으로만 테스트한다. */
class CompareTasteUseCaseTest {

    private val boards = TasteTestBoards()
    private val analyses = TasteTestAnalyses()
    private val spaces = TasteTestSpaces()
    private val taste: CompareTasteUseCase = CompareTasteService(boards, analyses, spaces)

    private fun done(profile: RoomProfile, space: SpaceType? = null): RoomAnalysis =
        RoomAnalysis.request(RoomAnalysis.newId(), "/p.jpg", null, space = space).also {
            it.complete(profile)
            analyses.put(it)
        }

    private fun pending(): RoomAnalysis = RoomAnalysis.request(RoomAnalysis.newId(), "/p.jpg", null).also { analyses.put(it) }

    private fun board(owner: String, vararg photos: Pair<RoomAnalysis, BoardPhotoKind>, shared: Boolean = false): Board =
        Board.create(owner, BoardKind.INSPIRATION, "모아 둔 사진").also { b ->
            photos.forEach { (a, kind) -> b.addPhoto(a.id, kind = kind, shared = shared) }
            boards.save(b)
        }

    private fun space(owner: String, analysis: RoomAnalysis): MySpace = spaces.add(MySpace.save(owner, analysis, null))

    private fun rug() = RoomFurniture("Area Rugs", colors = setOf("beige"), materials = setOf("jute"))
    private fun lamp() = RoomFurniture("Floor Lamps", colors = setOf("white"), materials = setOf("rattan"))
    private fun bedroom() = done(
        RoomProfile(styles = setOf("japandi"), colors = setOf("beige", "gray"), materials = setOf("wood"), furniture = listOf(RoomFurniture("Beds", materials = setOf("wood")))),
        SpaceType.BEDROOM,
    )

    private val style = BoardPhotoKind.STYLE

    @Test
    fun `사진 한 장과 내 공간을 견줘 잘 맞는 점·모자란 점·채우면 좋을 품목을 준다`() {
        val photo = done(RoomProfile(styles = setOf("japandi", "natural"), colors = setOf("beige"), materials = setOf("wood"), furniture = listOf(rug(), lamp())))
        val b = board("m1", photo to style)
        val mine = space("m1", bedroom())

        val gap = taste.comparePhoto(ComparePhotoCommand("m1", b.id, photo.id, mine.id)).gap!!

        assertThat(gap.photoCount).isEqualTo(1)
        assertThat(gap.shared.map { it.aspect to it.value })
            .containsExactlyInAnyOrder(TasteAspect.STYLE to "japandi", TasteAspect.COLOR to "beige", TasteAspect.MATERIAL to "wood")
        assertThat(gap.missing.map { it.aspect to it.value })
            .containsExactlyInAnyOrder(TasteAspect.STYLE to "natural", TasteAspect.MATERIAL to "jute", TasteAspect.MATERIAL to "rattan")
        assertThat(gap.roomOnly.map { it.value }).containsExactly("gray")
        assertThat(gap.matchPercent).isEqualTo(50)
        assertThat(gap.suggestions.map { it.category }).containsExactly("Area Rugs", "Floor Lamps")
        assertThat(gap.suggestions.first().materials).containsExactly("jute")
    }

    @Test
    fun `사진을 고르지 않으면 모아 둔 스타일 사진들과 견주고, 우리 집 사진·내 공간 사진은 뺀다`() {
        val room = bedroom()
        board(
            "m1",
            done(RoomProfile(styles = setOf("japandi", "natural"), colors = setOf("beige"), materials = setOf("wood"), furniture = listOf(rug(), lamp()))) to style,
            done(RoomProfile(styles = setOf("japandi", "natural"), colors = setOf("beige", "white"), materials = setOf("wood", "rattan"), furniture = listOf(rug(), lamp()))) to style,
            done(RoomProfile(styles = setOf("japandi"), colors = setOf("beige"), materials = setOf("wood"), furniture = listOf(rug()))) to style,
            done(RoomProfile(styles = setOf("industrial"))) to BoardPhotoKind.MY_HOME,
            room to BoardPhotoKind.MY_HOME,
        )
        val mine = space("m1", room)

        val gap = taste.compareCollected("m1", mine.id).gap!!

        assertThat(gap.photoCount).isEqualTo(3)
        // 사진 3장 → 2장 이상 나온 것만 '자주' (white 는 1장이라 빠진다)
        assertThat(gap.missing.map { it.value }).containsExactlyInAnyOrder("natural", "jute", "rattan")
        // (japandi 3 + beige 3 + wood 3) / (3+2+3+3+3+2) = 9/16
        assertThat(gap.matchPercent).isEqualTo(56)
        assertThat(gap.suggestions.map { it.category to it.count }).containsExactly("Area Rugs" to 3, "Floor Lamps" to 2)
    }

    @Test
    fun `집 구경에 올라온 남의 사진과도 견줄 수 있고, 볼 수 없는 사진이나 남의 공간과는 견줄 수 없다`() {
        val mine = space("m1", bedroom())
        val sharedPhoto = done(RoomProfile(styles = setOf("japandi")))
        val sharedBoard = board("m2", sharedPhoto to style, shared = true)
        val hiddenPhoto = done(RoomProfile(styles = setOf("modern")))
        val hiddenBoard = board("m2", hiddenPhoto to style)
        val theirs = space("m2", bedroom())

        assertThat(taste.comparePhoto(ComparePhotoCommand("m1", sharedBoard.id, sharedPhoto.id, mine.id)).gap!!.matchPercent).isEqualTo(100)
        assertThatThrownBy { taste.comparePhoto(ComparePhotoCommand("m1", hiddenBoard.id, hiddenPhoto.id, mine.id)) }
            .isInstanceOf(BoardException.NotFound::class.java)
        assertThatThrownBy { taste.comparePhoto(ComparePhotoCommand("m1", sharedBoard.id, sharedPhoto.id, theirs.id)) }
            .isInstanceOf(RoomAnalysisException.SpaceNotFound::class.java)
    }

    @Test
    fun `사진이 없거나 읽는 중이거나 내 공간 사진 자신이면 견주지 않고 까닭을 준다`() {
        val room = bedroom()
        val mine = space("m1", room)
        assertThat(taste.compareCollected("m1", mine.id).notReady).isEqualTo(TasteComparison.NotReady.NO_PHOTOS)

        val waitingPhoto = pending()
        val b = board("m1", waitingPhoto to style, room to BoardPhotoKind.MY_HOME)
        assertThat(taste.comparePhoto(ComparePhotoCommand("m1", b.id, waitingPhoto.id, mine.id)).notReady)
            .isEqualTo(TasteComparison.NotReady.PHOTO_ANALYZING)
        assertThat(taste.comparePhoto(ComparePhotoCommand("m1", b.id, room.id, mine.id)).notReady)
            .isEqualTo(TasteComparison.NotReady.SAME_PHOTO)

        val ready = done(RoomProfile(styles = setOf("modern")))
        val withReady = board("m1", ready to style)
        val waitingSpace = space("m1", pending())
        assertThat(taste.comparePhoto(ComparePhotoCommand("m1", withReady.id, ready.id, waitingSpace.id)).notReady)
            .isEqualTo(TasteComparison.NotReady.SPACE_ANALYZING)
    }
}

private class TasteTestBoards : BoardRepository {
    private val store = linkedMapOf<String, Board>()
    override fun save(board: Board): Board = board.also { store[it.id] = it }
    override fun findById(id: String): Board? = store[id]
    override fun findByOwnerIdOrderByCreatedAtDesc(ownerId: String): List<Board> = store.values.filter { it.ownerId == ownerId }.reversed()
    override fun findByVisibilityOrderByCreatedAtDesc(visibility: Visibility, limit: Limit): List<Board> =
        store.values.filter { it.visibility == visibility }.reversed().take(limit.max())
    override fun findByOwnerIdInAndVisibilityOrderByCreatedAtDesc(ownerIds: Collection<String>, visibility: Visibility, limit: Limit): List<Board> =
        store.values.filter { it.ownerId in ownerIds && it.visibility == visibility }.reversed().take(limit.max())
    override fun findDistinctByPhotosSharedOrderByCreatedAtDesc(shared: Boolean, limit: Limit): List<Board> =
        store.values.filter { b -> b.photos().any { it.shared == shared } }.reversed().take(limit.max())
    override fun delete(board: Board) {
        store.remove(board.id)
    }
    override fun findByPhotosAnalysisIdIn(analysisIds: Collection<String>): List<Board> = store.values.filter { b -> analysisIds.any(b::hasPhoto) }
    override fun existsByPhotosAnalysisId(analysisId: String): Boolean = store.values.any { it.hasPhoto(analysisId) }
}

private class TasteTestAnalyses : GetRoomAnalysisUseCase {
    private val store = mutableMapOf<String, RoomAnalysis>()
    fun put(analysis: RoomAnalysis) {
        store[analysis.id] = analysis
    }
    override fun get(analysisId: String): RoomAnalysis = store[analysisId] ?: throw RoomAnalysisException.NotFound(analysisId)
}

/** 내 공간은 목록만 쓴다 (나머지는 이 테스트와 상관없다) */
private class TasteTestSpaces : MySpaceUseCase {
    private val store = mutableListOf<MySpace>()
    fun add(space: MySpace): MySpace = space.also { store += it }
    override fun save(command: SaveMySpaceCommand): MySpace = throw UnsupportedOperationException()
    override fun list(memberId: String): List<MySpace> = store.filter { it.belongsTo(memberId) }
    override fun ofAnalysis(memberId: String, analysisId: String): MySpace? = store.firstOrNull { it.belongsTo(memberId) && it.analysisId == analysisId }
    override fun edit(command: EditMySpaceCommand): MySpace = throw UnsupportedOperationException()
    override fun delete(memberId: String, spaceId: String) = throw UnsupportedOperationException()
    override fun photo(memberId: String, spaceId: String): StoredPhoto = throw UnsupportedOperationException()
}
