package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.member.application.port.out.AnonymousLinkRepository
import com.swacademy.interior.member.application.port.out.EmailVerificationRepository
import com.swacademy.interior.member.application.port.out.MemberIdentityRepository
import com.swacademy.interior.member.application.port.out.PasswordCredentialRepository
import com.swacademy.interior.member.application.port.out.FollowRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.EmailVerification
import com.swacademy.interior.member.domain.Follow
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberIdentity
import com.swacademy.interior.member.domain.MemberStatus
import com.swacademy.interior.member.domain.PasswordCredential
import com.swacademy.interior.member.domain.VerificationPurpose
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

/** 회원 매핑(enum, 유일 제약)과 Spring Data 저장소를 실제 PostgreSQL에서 확인한다. */
@SpringBootTest(classes = [CatalogPersistenceIntegrationTest.TestApplication::class])
class MemberPersistenceIntegrationTest {

    @Autowired lateinit var members: MemberRepository
    @Autowired lateinit var links: AnonymousLinkRepository
    @Autowired lateinit var follows: FollowRepository
    @Autowired lateinit var identities: MemberIdentityRepository
    @Autowired lateinit var credentials: PasswordCredentialRepository
    @Autowired lateinit var verifications: EmailVerificationRepository
    @Autowired lateinit var tx: TransactionTemplate

    private fun subject() = UUID.randomUUID().toString()

    /** 같은 DB를 여러 테스트가 같이 쓰므로 닉네임이 겹치지 않게 (활동 회원 닉네임은 유일) */
    private fun nick(base: String) = base + UUID.randomUUID().toString().take(8)

    @Test
    fun `간편 로그인 연결로 회원을 찾고, 같은 제공자 번호는 두 회원에 연결되지 않는다`() {
        val subject = subject()
        val member = members.save(Member.join(AuthProvider.KAKAO, nick("나무결집")))
        identities.save(MemberIdentity.link(member.id, AuthProvider.KAKAO, subject))

        assertThat(identities.findByProviderAndProviderSubject(AuthProvider.KAKAO, subject)!!.memberId).isEqualTo(member.id)
        assertThat(identities.findByProviderAndProviderSubject(AuthProvider.GOOGLE, subject)).isNull()

        val other = members.save(Member.join(AuthProvider.KAKAO, nick("다른사람")))
        assertThatThrownBy { identities.save(MemberIdentity.link(other.id, AuthProvider.KAKAO, subject)) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Test
    fun `간편 로그인을 다른 회원으로 옮기면 주인만 바뀌고 유일 제약에 걸리지 않는다`() {
        val subject = subject()
        val old = members.save(Member.join(AuthProvider.GOOGLE, nick("예전계정")))
        val me = members.save(Member.joinWithEmail(nick("지금계정")))
        identities.save(MemberIdentity.link(old.id, AuthProvider.GOOGLE, subject))

        tx.executeWithoutResult { identities.findByProviderAndProviderSubject(AuthProvider.GOOGLE, subject)!!.transferTo(me.id) }

        assertThat(identities.findByProviderAndProviderSubject(AuthProvider.GOOGLE, subject)!!.memberId).isEqualTo(me.id)
        assertThat(identities.findByMemberId(old.id)).isEmpty()
    }

    @Test
    fun `이메일 로그인 정보는 이메일로 찾고, 같은 이메일은 두 번 저장되지 않는다`() {
        val email = "${subject().take(8)}@example.com"
        val member = members.save(Member.joinWithEmail(nick("오트밀하우스")))
        credentials.save(PasswordCredential.register(member.id, email, "hash"))

        assertThat(credentials.findByEmail(email)!!.memberId).isEqualTo(member.id)

        val other = members.save(Member.joinWithEmail(nick("다른사람")))
        assertThatThrownBy { credentials.save(PasswordCredential.register(other.id, email, "hash")) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Test
    fun `인증 코드는 가장 최근 것을 찾고, 기간 안에 보낸 개수를 센다`() {
        val email = "${subject().take(8)}@example.com"
        val base = Instant.parse("2026-12-09T00:00:00Z")
        verifications.save(EmailVerification.issue(email, VerificationPurpose.SIGN_UP, "h1", base))
        val latest = verifications.save(EmailVerification.issue(email, VerificationPurpose.SIGN_UP, "h2", base.plusSeconds(120)))

        assertThat(verifications.findFirstByEmailAndPurposeOrderByCreatedAtDesc(email, VerificationPurpose.SIGN_UP)!!.id).isEqualTo(latest.id)
        assertThat(verifications.countByEmailAndPurposeAndCreatedAtAfter(email, VerificationPurpose.SIGN_UP, base.plusSeconds(60))).isEqualTo(1)
        assertThat(verifications.countByEmailAndPurposeAndCreatedAtAfter(email, VerificationPurpose.PASSWORD_RESET, base)).isZero()
    }

    @Test
    fun `탈퇴 처리가 저장된다`() {
        val id = members.save(Member.join(AuthProvider.KAKAO, nick("나무결집"))).id

        tx.executeWithoutResult { members.findById(id)!!.withdraw() }

        val withdrawn = members.findById(id)!!
        assertThat(withdrawn.status).isEqualTo(MemberStatus.WITHDRAWN)
        assertThat(withdrawn.nickname).isEqualTo(Member.WITHDRAWN_NICKNAME)
    }

    @Test
    fun `활동 중인 회원의 닉네임은 대소문자 구분 없이 하나이고, 탈퇴한 회원 닉네임은 다시 쓸 수 있다`() {
        val name = nick("Wood")
        val first = members.save(Member.join(AuthProvider.KAKAO, name))

        assertThat(members.findFirstByNicknameIgnoreCaseAndStatus(name.lowercase(), MemberStatus.ACTIVE)!!.id).isEqualTo(first.id)
        assertThatThrownBy { members.save(Member.join(AuthProvider.KAKAO, name.uppercase())) }
            .isInstanceOf(DataIntegrityViolationException::class.java)

        tx.executeWithoutResult { members.findById(first.id)!!.withdraw() }
        assertThat(members.save(Member.join(AuthProvider.KAKAO, name)).nickname).isEqualTo(name)
    }

    @Test
    fun `가명 ID 연결을 저장하고 읽는다`() {
        val member = members.save(Member.join(AuthProvider.KAKAO, nick("나무결집")))
        val anonymousId = "u_" + UUID.randomUUID().toString().take(12)

        links.save(AnonymousLink.link(anonymousId, member.id))

        assertThat(links.findById(anonymousId)!!.belongsTo(member.id)).isTrue()
    }

    @Test
    fun `팔로우는 최근 순으로 읽히고, 같은 쌍은 두 번 저장되지 않는다`() {
        fun join(name: String) = members.save(Member.join(AuthProvider.DEV, nick(name))).id
        val me = join("나")
        val wood = join("나무결집")
        val sage = join("세이지룸")
        val base = Instant.parse("2026-12-07T00:00:00Z")
        follows.save(Follow.of(me, wood, base))
        follows.save(Follow.of(me, sage, base.plusSeconds(10)))

        assertThat(follows.findByFollowerIdOrderByFollowedAtDesc(me).map { it.followeeId }).containsExactly(sage, wood)
        assertThat(follows.findByFollowerIdAndFolloweeId(me, wood)).isNotNull()
        assertThat(follows.countByFolloweeId(wood)).isEqualTo(1)
        assertThat(members.findAllByIdIn(listOf(me, wood, "nope")).map { it.id }).containsExactlyInAnyOrder(me, wood)
        assertThatThrownBy { follows.save(Follow.of(me, wood)) }.isInstanceOf(DataIntegrityViolationException::class.java)
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { "jdbc:tc:postgresql:16-alpine:///interior" }
        }
    }
}
