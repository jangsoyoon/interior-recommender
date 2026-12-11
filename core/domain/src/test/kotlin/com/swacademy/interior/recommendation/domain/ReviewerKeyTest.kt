package com.swacademy.interior.recommendation.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class ReviewerKeyTest {

    @Test
    fun `같은 모델과 ID 면 같은 리뷰어`() {
        val account = ReviewerAccount.link("m1", ReviewerKey(ReviewerModel.ROOM, "U1"))

        assertThat(account.isSameReviewer(ReviewerKey(ReviewerModel.ROOM, "U1"))).isTrue()
        assertThat(account.isSameReviewer(ReviewerKey(ReviewerModel.DINING, "U1"))).isFalse()
    }

    @Test
    fun `빈 ID 나 빈 회원 번호로는 만들 수 없다`() {
        assertThatThrownBy { ReviewerKey(ReviewerModel.ROOM, " ") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { ReviewerAccount.link("", ReviewerKey(ReviewerModel.ROOM, "U1")) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
