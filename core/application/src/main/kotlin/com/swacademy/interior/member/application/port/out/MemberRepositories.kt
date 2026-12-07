package com.swacademy.interior.member.application.port.out

import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Follow
import com.swacademy.interior.member.domain.Member
import org.springframework.data.repository.Repository

/** 회원 저장소. Spring Data JPA가 직접 구현한다 (메서드 이름으로 쿼리) */
interface MemberRepository : Repository<Member, String> {
    fun save(member: Member): Member

    fun findById(id: String): Member?

    fun findByProviderAndProviderSubject(provider: AuthProvider, providerSubject: String): Member?

    /** 여러 회원을 한 번에 (다른 집 구경 카드의 주인 닉네임). 순서는 정해지지 않는다 */
    fun findAllByIdIn(ids: Collection<String>): List<Member>
}

/** 팔로우 */
interface FollowRepository : Repository<Follow, String> {
    fun save(follow: Follow): Follow

    fun delete(follow: Follow)

    fun findByFollowerIdAndFolloweeId(followerId: String, followeeId: String): Follow?

    /** 내가 팔로우한 회원, 최근에 팔로우한 순 */
    fun findByFollowerIdOrderByFollowedAtDesc(followerId: String): List<Follow>

    fun countByFolloweeId(followeeId: String): Long
}

/** 가명 ID ↔ 회원 연결 */
interface AnonymousLinkRepository : Repository<AnonymousLink, String> {
    fun save(link: AnonymousLink): AnonymousLink

    fun findById(anonymousId: String): AnonymousLink?
}
