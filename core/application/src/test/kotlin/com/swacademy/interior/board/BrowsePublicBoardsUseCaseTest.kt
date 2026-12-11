package com.swacademy.interior.board

import com.swacademy.interior.board.application.port.`in`.BrowsePublicBoardsUseCase
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.application.service.PublicBoardsService
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.data.domain.Limit

/** 집구경 (공개 보드 목록). UseCase 인터페이스 기준으로만 테스트한다. */
class BrowsePublicBoardsUseCaseTest {

    private val boards = PublicTestBoardRepository()
    private val nicknames = mutableMapOf("wood" to "나무결집", "sage" to "세이지룸")
    private val members = MemberDirectoryUseCase { ids -> nicknames.filterKeys { it in ids } }
    private val useCase: BrowsePublicBoardsUseCase = PublicBoardsService(boards, FakeProductRepository(), members)

    private fun board(owner: String, title: String, public: Boolean = true, photo: String? = "p-$title"): Board =
        boards.save(Board.create(owner, BoardKind.INSPIRATION, title).apply {
            photo?.let { addPhoto(it) }
            if (public) publish()
        })

    @Test
    fun `공개 보드만 최근에 만든 순으로 닉네임과 함께 보여 준다`() {
        board("wood", "원목 침실")
        board("wood", "숨긴 보드", public = false)
        board("sage", "세이지 침실")

        val found = useCase.recent(10)

        assertThat(found.map { it.summary.board.title }).containsExactly("세이지 침실", "원목 침실")
        assertThat(found.map { it.ownerNickname }).containsExactly("세이지룸", "나무결집")
        assertThat(found.first().summary.coverPhotoId).isEqualTo("p-세이지 침실")
    }

    @Test
    fun `빈 보드와 탈퇴한 회원의 보드는 빼고, limit 개까지만`() {
        board("wood", "빈 보드", photo = null)
        board("gone", "탈퇴한 회원 보드")
        board("wood", "A")
        board("sage", "B")

        assertThat(useCase.recent(10).map { it.summary.board.title }).containsExactly("B", "A")
        assertThat(useCase.recent(1)).hasSize(1)
        assertThatThrownBy { useCase.recent(0) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}

private class PublicTestBoardRepository : BoardRepository {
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
