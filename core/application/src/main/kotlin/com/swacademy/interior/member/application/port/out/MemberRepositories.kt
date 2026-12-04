package com.swacademy.interior.member.application.port.out

import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member
import org.springframework.data.repository.Repository

/** 회원 저장소. Spring Data JPA가 직접 구현한다 (메서드 이름으로 쿼리) */
interface MemberRepository : Repository<Member, String> {
    fun save(member: Member): Member

    fun findById(id: String): Member?

    fun findByProviderAndProviderSubject(provider: AuthProvider, providerSubject: String): Member?
}

/** 가명 ID ↔ 회원 연결 */
interface AnonymousLinkRepository : Repository<AnonymousLink, String> {
    fun save(link: AnonymousLink): AnonymousLink

    fun findById(anonymousId: String): AnonymousLink?
}
