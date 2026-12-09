package com.swacademy.interior.member.application

import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import com.swacademy.interior.member.application.port.out.FollowRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.application.service.FollowService
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Follow
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import com.swacademy.interior.member.domain.MemberStatus
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 팔로우 UseCase. 인터페이스 기준으로만 테스트한다. */
class FollowUseCaseTest {

    private val members = FollowTestMemberRepository()
    private val useCase: FollowUseCase = FollowService(members, FollowTestRepository())

    private fun member(name: String): Member = members.save(Member.join(AuthProvider.DEV, name))

    private val me = member("나")
    private val wood = member("나무결집")
    private val sage = member("세이지룸")

    @Test
    fun `팔로우하면 팔로우 목록에 최근에 팔로우한 순으로 보인다`() {
        assertThat(useCase.follow(me.id, wood.id)).isTrue()
        assertThat(useCase.follow(me.id, sage.id)).isTrue()

        assertThat(useCase.following(me.id).map { it.nickname }).containsExactly("세이지룸", "나무결집")
        assertThat(useCase.isFollowing(me.id, wood.id)).isTrue()
        assertThat(useCase.isFollowing(wood.id, me.id)).isFalse()  // 한쪽 방향만
    }

    @Test
    fun `같은 회원을 다시 팔로우하면 바뀌는 것이 없다`() {
        useCase.follow(me.id, wood.id)

        assertThat(useCase.follow(me.id, wood.id)).isFalse()
        assertThat(useCase.following(me.id)).hasSize(1)
    }

    @Test
    fun `팔로우를 끊으면 목록에서 빠지고, 팔로우하지 않은 회원은 끊을 것이 없다`() {
        useCase.follow(me.id, wood.id)

        assertThat(useCase.unfollow(me.id, wood.id)).isTrue()
        assertThat(useCase.unfollow(me.id, wood.id)).isFalse()
        assertThat(useCase.following(me.id)).isEmpty()
    }

    @Test
    fun `자기 자신, 없는 회원, 탈퇴한 회원은 팔로우할 수 없다`() {
        assertThatThrownBy { useCase.follow(me.id, me.id) }.isInstanceOf(MemberException.CannotFollowSelf::class.java)
        assertThatThrownBy { useCase.follow(me.id, "nope") }.isInstanceOf(MemberException.NotFound::class.java)

        sage.withdraw()
        assertThatThrownBy { useCase.follow(me.id, sage.id) }.isInstanceOf(MemberException.Withdrawn::class.java)
    }

    @Test
    fun `팔로우한 뒤 탈퇴한 회원은 팔로우 목록에서 빠진다`() {
        useCase.follow(me.id, wood.id)
        useCase.follow(me.id, sage.id)

        sage.withdraw()

        assertThat(useCase.following(me.id).map { it.nickname }).containsExactly("나무결집")
    }

    @Test
    fun `로그인하지 않았으면 팔로우 중이 아니다`() {
        assertThat(useCase.isFollowing(null, wood.id)).isFalse()
    }
}

private class FollowTestMemberRepository : MemberRepository {
    private val saved = linkedMapOf<String, Member>()
    override fun save(member: Member): Member = member.also { saved[it.id] = it }
    override fun findById(id: String): Member? = saved[id]
    override fun findAllByIdIn(ids: Collection<String>): List<Member> = saved.values.filter { it.id in ids }
    override fun findFirstByNicknameIgnoreCaseAndStatus(nickname: String, status: MemberStatus): Member? =
        saved.values.firstOrNull { it.nickname.equals(nickname, ignoreCase = true) && it.status == status }
}

/** 팔로우한 시각이 같아도 순서가 정해지게, 저장한 순서를 시각처럼 쓴다 */
private class FollowTestRepository : FollowRepository {
    private val saved = mutableListOf<Follow>()
    override fun save(follow: Follow): Follow = follow.also { saved += it }
    override fun delete(follow: Follow) {
        saved.remove(follow)
    }
    override fun findByFollowerIdAndFolloweeId(followerId: String, followeeId: String): Follow? =
        saved.firstOrNull { it.followerId == followerId && it.followeeId == followeeId }
    override fun findByFollowerIdOrderByFollowedAtDesc(followerId: String): List<Follow> =
        saved.filter { it.followerId == followerId }.reversed()
    override fun countByFolloweeId(followeeId: String): Long = saved.count { it.followeeId == followeeId }.toLong()
}
