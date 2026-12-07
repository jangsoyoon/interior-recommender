package com.swacademy.interior.member.application.service

import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import com.swacademy.interior.member.application.port.out.FollowRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.Follow
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class FollowService(
    private val members: MemberRepository,
    private val follows: FollowRepository,
) : FollowUseCase {

    /** 둘 다 활동 중인 회원이어야 한다. 같은 쌍을 동시에 두 번 누르면 DB 유일 제약이 두 번째를 막는다 */
    override fun follow(followerId: String, followeeId: String): Boolean {
        val follow = Follow.of(followerId, followeeId)  // 자기 자신이면 여기서 막힌다
        activeMember(followerId)
        activeMember(followeeId)
        if (follows.findByFollowerIdAndFolloweeId(followerId, followeeId) != null) return false
        follows.save(follow)
        return true
    }

    override fun unfollow(followerId: String, followeeId: String): Boolean {
        val follow = follows.findByFollowerIdAndFolloweeId(followerId, followeeId) ?: return false
        follows.delete(follow)
        return true
    }

    @Transactional(readOnly = true)
    override fun isFollowing(followerId: String?, followeeId: String): Boolean =
        followerId != null && follows.findByFollowerIdAndFolloweeId(followerId, followeeId) != null

    @Transactional(readOnly = true)
    override fun following(followerId: String): List<Member> {
        val ids = follows.findByFollowerIdOrderByFollowedAtDesc(followerId).map { it.followeeId }
        if (ids.isEmpty()) return emptyList()
        val byId = members.findAllByIdIn(ids).filter { it.isActive() }.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    private fun activeMember(memberId: String): Member {
        val member = members.findById(memberId) ?: throw MemberException.NotFound(memberId)
        if (!member.isActive()) throw MemberException.Withdrawn(memberId)
        return member
    }
}
