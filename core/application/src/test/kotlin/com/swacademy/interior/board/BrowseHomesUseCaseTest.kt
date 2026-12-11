package com.swacademy.interior.board

import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.analysis.domain.RoomProfile
import com.swacademy.interior.board.application.port.`in`.BrowseHomesUseCase
import com.swacademy.interior.board.application.port.`in`.HomeFeedCommand
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.application.service.BrowseHomesService
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.HomeFeedMode
import com.swacademy.interior.board.domain.LookDifference
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.data.domain.Limit

/** 다른 집 구경 (비슷한 집 / 새로운 분위기 / 한 가지만 다른 집). UseCase 인터페이스 기준으로만 테스트한다. */
class BrowseHomesUseCaseTest {

    private val boards = HomesTestBoardRepository()
    private val analyses = FakeAnalyses()
    /** 활동 중인 회원 닉네임. 여기 없는 회원은 탈퇴한 회원으로 본다 */
    private val nicknames = mutableMapOf("u1" to "나무결집", "u2" to "세이지룸", "u3" to "재팬디하우스", "u4" to "모노화이트",
        "u5" to "블랙앤우드", "u6" to "비공개씨", "u7" to "대기중", "member-me" to "나")
    private val useCase: BrowseHomesUseCase =
        BrowseHomesService(boards, analyses, MemberDirectoryUseCase { ids -> nicknames.filterKeys { it in ids } })

    private val me = "member-me"
    private val bed = listOf(RoomFurniture("Beds"))

    /** 내 침실: 미니멀 · 브라운/화이트 */
    private val mine = analyses.done("mine", RoomProfile(styles = setOf("Minimalist"), colors = setOf("Brown", "White"), furniture = bed))

    /** 공개한 우리 집 보드. 담은 상품이 공간 분석을 가리킨다 */
    private fun homeBoard(title: String, owner: String, profile: RoomProfile, public: Boolean = true): Board {
        val analysis = analyses.done("a-$title", profile)
        val board = Board.create(owner, BoardKind.HOME, title)
        board.pin("item-$title", analysisId = analysis.id)
        if (public) board.publish()
        return boards.save(board)
    }

    private fun inspirationBoard(title: String, owner: String, profile: RoomProfile): Board {
        val analysis = analyses.done("a-$title", profile)
        val board = Board.create(owner, BoardKind.INSPIRATION, title)
        board.addPhoto(analysis.id)
        board.publish()
        return boards.save(board)
    }

    /** 비슷한 집, 색만 다른 집, 스타일만 다른 집, 둘 다 다른 집, 다른 공간(다이닝) */
    private fun neighbors() {
        homeBoard("same", "u1", RoomProfile(setOf("Minimalist"), setOf("Brown", "White"), furniture = bed))
        homeBoard("colorOnly", "u2", RoomProfile(setOf("Minimalist"), setOf("Green", "White"), furniture = bed))
        homeBoard("styleOnly", "u3", RoomProfile(setOf("Japandi"), setOf("Brown", "White"), furniture = bed))
        inspirationBoard("both", "u4", RoomProfile(setOf("Modern"), setOf("Black", "Gray"), furniture = bed))
        homeBoard("dining", "u5", RoomProfile(setOf("Modern"), setOf("Black"), furniture = listOf(RoomFurniture("Tables"))))
    }

    private fun titles(mode: HomeFeedMode, viewer: String? = me) =
        useCase.feed(HomeFeedCommand(mine.id, mode, viewer)).homes.map { it.board.title }

    @Test
    fun `비슷한 집 모드는 같은 공간 종류의 집을 비슷한 순으로 보여 준다`() {
        neighbors()

        assertThat(titles(HomeFeedMode.SIMILAR)).containsExactly("same", "colorOnly", "styleOnly", "both")
    }

    @Test
    fun `새로운 분위기 모드는 스타일도 색도 다른 집만 보여 주고 무엇이 새로운지 알려 준다`() {
        neighbors()

        val feed = useCase.feed(HomeFeedCommand(mine.id, HomeFeedMode.DIFFERENT, me))

        assertThat(feed.homes.map { it.board.title }).containsExactly("both")
        val diff = feed.homes.single().comparison
        assertThat(diff.difference).isEqualTo(LookDifference.BOTH)
        assertThat(diff.newStyles).containsExactly("Modern")
        assertThat(diff.newColors).containsExactlyInAnyOrder("Black", "Gray")
        assertThat(feed.modelVersion).endsWith("-different")
    }

    @Test
    fun `한 가지만 다른 집 모드는 색만 또는 스타일만 다른 집을 덜 다른 순으로 보여 준다`() {
        neighbors()

        val feed = useCase.feed(HomeFeedCommand(mine.id, HomeFeedMode.ONE_STEP, me))

        // 색만 다른 집은 스타일이 같고 색도 화이트가 겹쳐서, 스타일만 다른 집보다 덜 다르다
        assertThat(feed.homes.map { it.board.title }).containsExactly("colorOnly", "styleOnly")
        assertThat(feed.homes.map { it.comparison.difference })
            .containsExactly(LookDifference.ONLY_COLOR, LookDifference.ONLY_STYLE)
    }

    @Test
    fun `우리 집 보드의 공간 사진은 비교에만 쓰고 추구미 보드 사진만 내보낸다`() {
        neighbors()

        val homes = useCase.feed(HomeFeedCommand(mine.id, HomeFeedMode.SIMILAR, me)).homes.associateBy { it.board.title }

        assertThat(homes.getValue("same").photoAnalysisId).isNull()
        assertThat(homes.getValue("both").photoAnalysisId).isEqualTo("a-both")
    }

    @Test
    fun `비공개 보드와 내 보드는 보여 주지 않는다`() {
        neighbors()
        homeBoard("private", "u6", RoomProfile(setOf("Minimalist"), setOf("Brown", "White"), furniture = bed), public = false)
        homeBoard("myOwn", me, RoomProfile(setOf("Minimalist"), setOf("Brown", "White"), furniture = bed))

        assertThat(titles(HomeFeedMode.SIMILAR)).doesNotContain("private", "myOwn")
        // 로그인하지 않았으면 내 보드를 가릴 수 없으니 공개 보드는 다 후보다
        assertThat(titles(HomeFeedMode.SIMILAR, viewer = null)).contains("myOwn").doesNotContain("private")
    }

    @Test
    fun `분석이 안 끝난 보드는 건너뛰고, 기준 공간 분석이 안 끝났으면 예외가 난다`() {
        neighbors()
        val pending = analyses.pending("a-pending")
        boards.save(Board.create("u7", BoardKind.INSPIRATION, "pending").apply { addPhoto(pending.id); publish() })

        assertThat(titles(HomeFeedMode.SIMILAR)).doesNotContain("pending")
        assertThatThrownBy { useCase.feed(HomeFeedCommand(pending.id)) }
            .isInstanceOf(BoardException.PhotoNotAnalyzed::class.java)
    }

    @Test
    fun `카드에 보드 주인 닉네임이 붙고, 탈퇴한 회원의 보드는 빠진다`() {
        neighbors()
        nicknames.remove("u2")  // 색만 다른 집의 주인이 탈퇴

        val homes = useCase.feed(HomeFeedCommand(mine.id, HomeFeedMode.SIMILAR, me)).homes

        assertThat(homes.map { it.board.title }).doesNotContain("colorOnly")
        assertThat(homes.first { it.board.title == "same" }.ownerNickname).isEqualTo("나무결집")
    }
}

private class FakeAnalyses : GetRoomAnalysisUseCase {
    private val store = mutableMapOf<String, RoomAnalysis>()

    fun done(id: String, profile: RoomProfile, image: FloatArray? = null): RoomAnalysis =
        RoomAnalysis.request(id, "/photos/$id.jpg", null).also {
            it.complete(profile, image)
            store[id] = it
        }

    fun pending(id: String): RoomAnalysis = RoomAnalysis.request(id, "/photos/$id.jpg", null).also { store[id] = it }

    override fun get(analysisId: String): RoomAnalysis =
        store[analysisId] ?: throw RoomAnalysisException.NotFound(analysisId)
}

private class HomesTestBoardRepository : BoardRepository {
    private val store = linkedMapOf<String, Board>()
    override fun save(board: Board): Board = board.also { store[it.id] = it }
    override fun findById(id: String): Board? = store[id]
    override fun findDistinctByPhotosSharedOrderByCreatedAtDesc(shared: Boolean, limit: Limit): List<Board> =
        store.values.filter { b -> b.photos().any { it.shared == shared } }.reversed().take(limit.max())
    override fun findByOwnerIdOrderByCreatedAtDesc(ownerId: String): List<Board> =
        store.values.filter { it.ownerId == ownerId }.reversed()
    override fun findByVisibilityOrderByCreatedAtDesc(visibility: Visibility, limit: Limit): List<Board> =
        store.values.filter { it.visibility == visibility }.reversed().take(limit.max())

    override fun findByOwnerIdInAndVisibilityOrderByCreatedAtDesc(ownerIds: Collection<String>, visibility: Visibility, limit: Limit): List<Board> =
        store.values.filter { it.ownerId in ownerIds && it.visibility == visibility }.reversed().take(limit.max())
    override fun delete(board: Board) {
        store.remove(board.id)
    }
    override fun existsByPhotosAnalysisId(analysisId: String): Boolean = store.values.any { it.hasPhoto(analysisId) }
    override fun findByPhotosAnalysisIdIn(analysisIds: Collection<String>): List<Board> = store.values.filter { b -> analysisIds.any(b::hasPhoto) }
}
