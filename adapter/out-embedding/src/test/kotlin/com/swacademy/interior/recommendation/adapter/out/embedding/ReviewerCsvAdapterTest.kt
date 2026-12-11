package com.swacademy.interior.recommendation.adapter.out.embedding

import com.swacademy.interior.recommendation.domain.ReviewerModel
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ReviewerCsvAdapterTest {

    @TempDir
    lateinit var temp: Path

    private fun adapter(): ReviewerCsvAdapter {
        Files.writeString(
            temp.resolve("reviewers.csv"),
            """
            user_id,model,review_count,first_at,last_at
            U1,dining,2,100,200
            U1,room,1,300,300
            U2,room,6,100,900
            """.trimIndent() + "\n",
        )
        Files.writeString(
            temp.resolve("reviews.csv"),
            """
            user_id,model,item_id,rating,title,reviewed_at
            U1,dining,T2,4.0,"Nice, but small",200
            U1,dining,T1,5.0,Great,100
            U1,room,B1,3.0,ok,300
            """.trimIndent() + "\n",
        )
        return ReviewerCsvAdapter(ReviewerProperties(temp.toString()))
    }

    @Test
    fun `같은 리뷰어도 모델마다 따로 찾고, 리뷰는 오래된 순이며 쉼표 든 제목도 읽는다`() {
        val adapter = adapter()

        assertThat(adapter.summary(ReviewerModel.DINING, "U1")!!.reviewCount).isEqualTo(2)
        assertThat(adapter.summary(ReviewerModel.ROOM, "U1")!!.reviewCount).isEqualTo(1)
        assertThat(adapter.reviewsOf(ReviewerModel.DINING, "U1").map { it.title }).containsExactly("Great", "Nice, but small")
    }

    @Test
    fun `둘러보기는 리뷰 수로 거르고 seed 가 같으면 같은 사람들이다`() {
        val adapter = adapter()

        assertThat(adapter.sample(null, minReviews = 5, limit = 10, seed = 1).map { it.id }).containsExactly("U2")
        assertThat(adapter.sample(null, 1, 10, seed = 7).map { it.id }).isEqualTo(adapter.sample(null, 1, 10, seed = 7).map { it.id })
    }

    @Test
    fun `폴더가 없으면 꺼진 상태`() {
        val adapter = ReviewerCsvAdapter(ReviewerProperties(null))

        assertThat(adapter.isEnabled()).isFalse()
        assertThat(adapter.summary(ReviewerModel.DINING, "U1")).isNull()
    }
}
