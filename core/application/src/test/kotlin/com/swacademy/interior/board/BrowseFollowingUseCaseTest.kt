package com.swacademy.interior.board

import com.swacademy.interior.board.application.port.`in`.BrowseFollowingUseCase
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.application.service.FollowingBoardsService
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.recommendation.application.fake.CHAIRS
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import com.swacademy.interior.recommendation.application.fake.product
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.data.domain.Limit

/** 팔로우 피드. UseCase 인터페이스 기준으로만 테스트한다. */
class BrowseFollowingUseCaseTest {

    private val boards = FollowingTestBoardRepository()
    private val products = FakeProductRepository()
    private val follows = FakeFollows()
    private val useCase: BrowseFollowingUseCase = FollowingBoardsService(boards, products, follows)

    private val me = "member-me"
    private val wood = Member.join(AuthProvider.DEV, "나무결집")
    private val sage = Member.join(AuthProvider.DEV, "세이지룸")
    private val stranger = Member.join(AuthProvider.DEV, "모르는사람")

    private fun board(owner: Member, title: String, public: Boolean = true, kind: BoardKind = BoardKind.HOME): Board =
        boards.save(Board.create(owner.id, kind, title).apply { if (public) publish() })

    @Test
    fun `팔로우한 회원들의 공개 보드만 최근에 만든 순으로 닉네임과 함께 보여 준다`() {
        follows.following[me] = listOf(wood, sage)
        board(wood, "원목 침실")
        board(wood, "숨긴 보드", public = false)
        board(stranger, "모르는 사람 보드")
        board(sage, "세이지 침실")

        val feed = useCase.boards(me)

        assertThat(feed.map { it.summary.board.title }).containsExactly("세이지 침실", "원목 침실")
        assertThat(feed.map { it.ownerNickname }).containsExactly("세이지룸", "나무결집")
    }

    @Test
    fun `대표 상품은 마지막에 담은 상품, 추구미 보드는 마지막에 올린 사진이다`() {
        follows.following[me] = listOf(wood)
        val chair = product("C1", CHAIRS)
        products.save(chair)
        board(wood, "원목 침실").pin("C1")
        board(wood, "추구미", kind = BoardKind.INSPIRATION).addPhoto("photo-1")

        val feed = useCase.boards(me).associateBy { it.summary.board.title }

        assertThat(feed.getValue("원목 침실").summary.cover?.id).isEqualTo(chair.id)
        assertThat(feed.getValue("추구미").summary.coverPhotoId).isEqualTo("photo-1")
    }

    @Test
    fun `팔로우한 회원이 없으면 빈 목록이다`() {
        board(wood, "원목 침실")

        assertThat(useCase.boards(me)).isEmpty()
    }
}

/** 팔로우 목록만 정해 두는 가짜 (팔로우 규칙은 FollowUseCaseTest가 확인한다) */
private class FakeFollows : FollowUseCase {
    val following = mutableMapOf<String, List<Member>>()
    override fun follow(followerId: String, followeeId: String): Boolean = error("이 테스트에서는 쓰지 않음")
    override fun unfollow(followerId: String, followeeId: String): Boolean = error("이 테스트에서는 쓰지 않음")
    override fun isFollowing(followerId: String?, followeeId: String): Boolean =
        following[followerId].orEmpty().any { it.id == followeeId }
    override fun following(followerId: String): List<Member> = following[followerId].orEmpty()
}

private class FollowingTestBoardRepository : BoardRepository {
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
