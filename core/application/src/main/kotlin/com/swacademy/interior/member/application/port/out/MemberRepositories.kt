package com.swacademy.interior.member.application.port.out

import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.EmailVerification
import com.swacademy.interior.member.domain.Follow
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberIdentity
import com.swacademy.interior.member.domain.MemberStatus
import com.swacademy.interior.member.domain.PasswordCredential
import com.swacademy.interior.member.domain.VerificationPurpose
import java.time.Instant
import org.springframework.data.repository.Repository

/** 회원 저장소. Spring Data JPA가 직접 구현한다 (메서드 이름으로 쿼리) */
interface MemberRepository : Repository<Member, String> {
    fun save(member: Member): Member

    fun findById(id: String): Member?

    /** 닉네임 중복 확인 (대소문자 구분 없이, 활동 중인 회원만) */
    fun findFirstByNicknameIgnoreCaseAndStatus(nickname: String, status: MemberStatus): Member?

    /** 여러 회원을 한 번에 (다른 집 구경 카드의 주인 닉네임). 순서는 정해지지 않는다 */
    fun findAllByIdIn(ids: Collection<String>): List<Member>
}

/** 간편 로그인 연결 */
interface MemberIdentityRepository : Repository<MemberIdentity, String> {
    fun save(identity: MemberIdentity): MemberIdentity

    fun delete(identity: MemberIdentity)

    fun findByProviderAndProviderSubject(provider: AuthProvider, providerSubject: String): MemberIdentity?

    fun findByMemberId(memberId: String): List<MemberIdentity>
}

/** 이메일·비밀번호 로그인 정보 (회원 번호가 키) */
interface PasswordCredentialRepository : Repository<PasswordCredential, String> {
    fun save(credential: PasswordCredential): PasswordCredential

    fun delete(credential: PasswordCredential)

    fun findById(memberId: String): PasswordCredential?

    /** 이메일은 소문자로 맞춰 저장한다 (Email.normalized) */
    fun findByEmail(email: String): PasswordCredential?
}

/** 이메일 인증 코드 */
interface EmailVerificationRepository : Repository<EmailVerification, String> {
    fun save(verification: EmailVerification): EmailVerification

    fun findById(id: String): EmailVerification?

    /** 가장 최근에 보낸 코드 (코드 확인은 마지막 코드로만) */
    fun findFirstByEmailAndPurposeOrderByCreatedAtDesc(email: String, purpose: VerificationPurpose): EmailVerification?

    /** 재발송 제한용 */
    fun countByEmailAndPurposeAndCreatedAtAfter(email: String, purpose: VerificationPurpose, since: Instant): Long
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
