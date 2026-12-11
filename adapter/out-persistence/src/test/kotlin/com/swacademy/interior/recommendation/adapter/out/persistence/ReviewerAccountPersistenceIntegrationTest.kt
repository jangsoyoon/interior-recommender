package com.swacademy.interior.recommendation.adapter.out.persistence

import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.recommendation.application.port.out.ReviewerAccountRepository
import com.swacademy.interior.recommendation.domain.ReviewerAccount
import com.swacademy.interior.recommendation.domain.ReviewerKey
import com.swacademy.interior.recommendation.domain.ReviewerModel
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.util.UUID

/** 회원 ↔ 리뷰어 연결(V16)을 실제 PostgreSQL에서 확인한다 */
@SpringBootTest(classes = [CatalogPersistenceIntegrationTest.TestApplication::class])
class ReviewerAccountPersistenceIntegrationTest {

    @Autowired lateinit var members: MemberRepository
    @Autowired lateinit var accounts: ReviewerAccountRepository

    private fun member() = members.save(Member.joinWithEmail("시연" + UUID.randomUUID().toString().take(8))).id
    private fun reviewer() = ReviewerKey(ReviewerModel.ROOM, "R" + UUID.randomUUID().toString().take(12).uppercase())

    @Test
    fun `회원으로도 리뷰어로도 찾고, 같은 리뷰어는 두 회원에 연결되지 않는다`() {
        val me = member()
        val key = reviewer()
        accounts.save(ReviewerAccount.link(me, key))

        assertThat(accounts.findByMemberId(me)!!.reviewer).isEqualTo(key)
        assertThat(accounts.findByReviewer(key)!!.memberId).isEqualTo(me)
        assertThat(accounts.findByReviewer(ReviewerKey(ReviewerModel.DINING, key.reviewerId))).isNull()
        assertThat(accounts.findByMemberId("nope")).isNull()

        assertThatThrownBy { accounts.save(ReviewerAccount.link(member(), key)) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { "jdbc:tc:postgresql:16-alpine:///interior" }
        }
    }
}
