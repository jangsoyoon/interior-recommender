package com.swacademy.interior.board

import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.board.application.port.`in`.PinFeedUseCase
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.application.service.PinFeedService
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.member.domain.Member
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.data.domain.Limit
import java.time.Instant

/** 집구경 핀 피드. UseCase 인터페이스 기준으로만 테스트한다. */
class PinFeedUseCaseTest {

    private val boards = PinTestBoardRepository()
    private val nicknames = mapOf("wood" to "나무결집", "sage" to "세이지룸", "me" to "나")
    private val members = MemberDirectoryUseCase { ids -> nicknames.filterKeys { it in ids } }
    private val followed = mutableSetOf<Pair<String, String>>()
    private val follows = object : FollowUseCase {
        override fun follow(followerId: String, followeeId: String) = followed.add(followerId to followeeId)
        override fun unfollow(followerId: String, followeeId: String) = followed.remove(followerId to followeeId)
        override fun isFollowing(followerId: String?, followeeId: String) = followerId != null && (followerId to followeeId) in followed
        override fun following(followerId: String): List<Member> = emptyList()
    }
    private val analyses = object : GetRoomAnalysisUseCase {
        override fun get(analysisId: String): RoomAnalysis = throw RoomAnalysisException.NotFound(analysisId)
    }
    private val feed: PinFeedUseCase = PinFeedService(boards, members, follows, analyses)

    private var clock = Instant.parse("2026-12-01T00:00:00Z")

    /** shared = true 면 올린 사진을 모두 집 구경에 올린다 (공개 단위는 사진 한 장) */
    private fun board(owner: String, title: String, vararg photos: String, shared: Boolean = true): Board =
        boards.save(Board.create(owner, BoardKind.INSPIRATION, title).apply {
            photos.forEach { clock = clock.plusSeconds(60); addPhoto(it, clock, shared = shared) }
        })

    @Test
    fun `집 구경에 올린 사진만 한 장씩 핀이 되고, 최근순과 많이 저장된 순으로 볼 수 있다`() {
        val wood = board("wood", "원목", "p1", "p2")
        board("sage", "세이지", "p3")
        board("wood", "숨긴", "hidden", shared = false)
        val mine = board("me", "내 저장", shared = false)
        mine.savePhoto(wood, "p1")

        assertThat(feed.recent(10).map { it.photo.analysisId }).containsExactly("p3", "p2", "p1")
        val popular = feed.popular(10)
        assertThat(popular.first().photo.analysisId).isEqualTo("p1")
        assertThat(popular.first().saveCount).isEqualTo(1)
        assertThat(popular.first().ownerNickname).isEqualTo("나무결집")
    }

    @Test
    fun `같은 보드라도 집 구경에 올린 사진만 피드·프로필에 나오고, 안 올린 사진은 남이 열 수 없다`() {
        val wood = board("wood", "원목", "p1", "p2", shared = false)
        wood.sharePhoto("p2", true)

        assertThat(feed.recent(10).map { it.photo.analysisId }).containsExactly("p2")
        assertThat(feed.ofMember("wood", "me").pins.map { it.photo.analysisId }).containsExactly("p2")
        assertThatThrownBy { feed.pin(wood.id, "p1", "me") }.isInstanceOf(BoardException.PhotoNotFound::class.java)
        assertThat(feed.pin(wood.id, "p1", "wood").mine).isTrue()
        assertThat(feed.pin(wood.id, "p2", "me").mine).isFalse()

        wood.sharePhoto("p2", false)
        assertThat(feed.recent(10)).isEmpty()
    }

    @Test
    fun `비슷한 사진은 따로 부르고, 기준 사진의 분석이 없으면 빈 목록이다`() {
        val wood = board("wood", "원목", "p1", "p2")
        board("sage", "세이지", "p3")

        assertThat(feed.similar(wood.id, "p1", null)).isEmpty()
        assertThatThrownBy { feed.similar(wood.id, "nope", null) }.isInstanceOf(BoardException.PhotoNotFound::class.java)
    }

    @Test
    fun `내 보드에 올린 사진이 다른 보드에 저장된 수를 사진별과 합계로 준다`() {
        val wood = board("wood", "원목", "p1", "p2", "p3")
        board("sage", "세이지").savePhoto(wood, "p1")
        board("me", "내 저장").apply {
            savePhoto(wood, "p1")
            savePhoto(wood, "p2")
        }

        val saves = feed.boardSaves(wood.id, "wood")

        assertThat(saves.byPhoto).containsExactlyInAnyOrderEntriesOf(mapOf("p1" to 2, "p2" to 1))
        assertThat(saves.total).isEqualTo(3)
    }

    @Test
    fun `저장해 온 사진은 내 보드의 저장 수에 들어가지 않는다`() {
        val wood = board("wood", "원목", "p1")
        val sage = board("sage", "세이지", "p9")
        sage.savePhoto(wood, "p1")
        board("me", "내 저장").savePhoto(sage, "p1")

        assertThat(feed.boardSaves(sage.id, "sage").byPhoto).isEmpty()
    }

    @Test
    fun `내 추구미 보드에 담긴 사진을 모아 피드에서 저장됨으로 보여 준다`() {
        val wood = board("wood", "원목", "p1", "p2")
        board("me", "내 저장", shared = false).savePhoto(wood, "p1")

        assertThat(feed.savedBy("me")).containsExactly("p1")
        assertThat(feed.savedBy("nobody")).isEmpty()
    }

    @Test
    fun `저장해 온 사진은 새 핀이 되지 않는다`() {
        val wood = board("wood", "원목", "p1")
        board("sage", "세이지", "p3").savePhoto(wood, "p1")

        assertThat(feed.recent(10).map { it.photo.analysisId }).containsExactly("p3", "p1")
    }

    @Test
    fun `핀 하나를 열면 올린 사람의 다른 사진과 팔로우 여부를 함께 준다`() {
        val wood = board("wood", "원목", "p1", "p2")
        board("wood", "원목 2", "p4")
        follows.follow("me", "wood")

        val detail = feed.pin(wood.id, "p1", "me")

        assertThat(detail.pin.boardTitle).isEqualTo("원목")
        assertThat(detail.following).isTrue()
        assertThat(detail.mine).isFalse()
        assertThat(detail.moreFromOwner.map { it.photo.analysisId }).containsExactly("p4", "p2")
        assertThatThrownBy { feed.pin(wood.id, "nope", "me") }.isInstanceOf(BoardException.PhotoNotFound::class.java)
    }
}

private class PinTestBoardRepository : BoardRepository {
    private val store = linkedMapOf<String, Board>()
    override fun save(board: Board): Board = board.also { store[it.id] = it }
    override fun findById(id: String): Board? = store[id]
    override fun findDistinctByPhotosSharedOrderByCreatedAtDesc(shared: Boolean, limit: Limit): List<Board> =
        store.values.filter { b -> b.photos().any { it.shared == shared } }.reversed().take(limit.max())
    override fun findByOwnerIdOrderByCreatedAtDesc(ownerId: String): List<Board> = store.values.filter { it.ownerId == ownerId }.reversed()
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
