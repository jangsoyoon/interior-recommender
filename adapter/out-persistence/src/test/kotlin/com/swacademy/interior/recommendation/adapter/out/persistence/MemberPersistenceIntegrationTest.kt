package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.member.application.port.out.AnonymousLinkRepository
import com.swacademy.interior.member.application.port.out.FollowRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Follow
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberStatus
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
    @Autowired lateinit var tx: TransactionTemplate

    private fun subject() = UUID.randomUUID().toString()

    @Test
    fun `제공자와 제공자 번호로 회원을 찾는다`() {
        val subject = subject()
        val saved = members.save(Member.join(AuthProvider.KAKAO, subject, "나무결집"))

        val found = members.findByProviderAndProviderSubject(AuthProvider.KAKAO, subject)!!

        assertThat(found.id).isEqualTo(saved.id)
        assertThat(found.nickname).isEqualTo("나무결집")
        assertThat(members.findByProviderAndProviderSubject(AuthProvider.GOOGLE, subject)).isNull()
    }

    @Test
    fun `같은 제공자 번호로 두 번 가입할 수 없다`() {
        val subject = subject()
        members.save(Member.join(AuthProvider.GOOGLE, subject, "첫번째"))

        assertThatThrownBy { members.save(Member.join(AuthProvider.GOOGLE, subject, "두번째")) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Test
    fun `탈퇴 처리가 저장되고 제공자 번호로는 더 찾히지 않는다`() {
        val subject = subject()
        val id = members.save(Member.join(AuthProvider.KAKAO, subject, "나무결집")).id

        tx.executeWithoutResult { members.findById(id)!!.withdraw() }

        val withdrawn = members.findById(id)!!
        assertThat(withdrawn.status).isEqualTo(MemberStatus.WITHDRAWN)
        assertThat(withdrawn.nickname).isEqualTo(Member.WITHDRAWN_NICKNAME)
        assertThat(members.findByProviderAndProviderSubject(AuthProvider.KAKAO, subject)).isNull()
    }

    @Test
    fun `가명 ID 연결을 저장하고 읽는다`() {
        val member = members.save(Member.join(AuthProvider.KAKAO, subject(), "나무결집"))
        val anonymousId = "u_" + UUID.randomUUID().toString().take(12)

        links.save(AnonymousLink.link(anonymousId, member.id))

        assertThat(links.findById(anonymousId)!!.belongsTo(member.id)).isTrue()
    }

    @Test
    fun `팔로우는 최근 순으로 읽히고, 같은 쌍은 두 번 저장되지 않는다`() {
        fun join(name: String) = members.save(Member.join(AuthProvider.DEV, "dev:${UUID.randomUUID()}", name)).id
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
