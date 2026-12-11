package com.swacademy.interior.recommendation.adapter.out.embedding

import com.swacademy.interior.recommendation.application.port.out.ReviewerDirectoryPort
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.Review
import com.swacademy.interior.recommendation.domain.ReviewerModel
import com.swacademy.interior.recommendation.domain.ReviewerSummary
import org.apache.commons.csv.CSVFormat
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import kotlin.random.Random

/**
 * "리뷰어로 체험하기" 데이터: interior-data scripts/export_reviewers.py 결과(out/backend/reviewers/)를 메모리에 올린다.
 *   reviewers.csv  user_id, model, review_count, first_at, last_at
 *   reviews.csv    user_id, model, item_id, rating, title, reviewed_at  (리뷰 제목만)
 * interior.reviewers.dir 이 비어 있으면 꺼진 상태 (목록이 비고, 들어가면 없는 리뷰어)
 */
@Component
class ReviewerCsvAdapter(
    properties: ReviewerProperties,
) : ReviewerDirectoryPort {
    private val log = LoggerFactory.getLogger(javaClass)

    private class Key(val model: ReviewerModel, val id: String) {
        override fun equals(other: Any?) = other is Key && other.model == model && other.id == id
        override fun hashCode() = 31 * model.hashCode() + id.hashCode()
    }

    private val summaries: Map<Key, ReviewerSummary>
    private val reviews: Map<Key, List<Review>>

    init {
        val dir = properties.dir?.takeIf { it.isNotBlank() }?.let(Path::of)
        if (dir == null || !Files.exists(dir.resolve("reviewers.csv"))) {
            summaries = emptyMap()
            reviews = emptyMap()
            log.info("interior.reviewers.dir 가 없어 리뷰어로 체험하기를 끕니다")
        } else {
            summaries = read(dir.resolve("reviewers.csv")) { r ->
                val model = ReviewerModel.of(r["model"]) ?: return@read null
                Key(model, r["user_id"]) to ReviewerSummary(
                    r["user_id"], model, r["review_count"].toInt(),
                    Instant.ofEpochSecond(r["first_at"].toLong()), Instant.ofEpochSecond(r["last_at"].toLong()),
                )
            }.toMap()
            reviews = read(dir.resolve("reviews.csv")) { r ->
                val model = ReviewerModel.of(r["model"]) ?: return@read null
                Key(model, r["user_id"]) to Review(
                    ProductId(r["item_id"]), r["rating"].toDoubleOrNull(), r["title"],
                    Instant.ofEpochSecond(r["reviewed_at"].toLong()),
                )
            }.groupBy({ it.first }, { it.second })
            log.info("리뷰어로 체험하기: 리뷰어 {}명, 리뷰 {}개 ({})", summaries.size, reviews.values.sumOf { it.size }, dir)
        }
    }

    override fun isEnabled(): Boolean = summaries.isNotEmpty()

    override fun summary(model: ReviewerModel, reviewerId: String): ReviewerSummary? = summaries[Key(model, reviewerId)]

    override fun reviewsOf(model: ReviewerModel, reviewerId: String): List<Review> =
        reviews[Key(model, reviewerId)].orEmpty().sortedBy { it.reviewedAt }

    override fun sample(model: ReviewerModel?, minReviews: Int, limit: Int, seed: Long): List<ReviewerSummary> =
        summaries.values
            .filter { (model == null || it.model == model) && it.reviewCount >= minReviews }
            .sortedWith(compareBy({ it.model }, { it.id }))   // 섞기 전 순서를 고정해야 seed 가 같으면 결과가 같다
            .shuffled(Random(seed))
            .take(limit)

    private fun <T> read(file: Path, map: (org.apache.commons.csv.CSVRecord) -> T?): List<T> =
        Files.newBufferedReader(file).use { reader ->
            CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get().parse(reader).mapNotNull(map)
        }
}

/** @param dir interior-data/out/backend/reviewers (비우면 끔) */
@ConfigurationProperties(prefix = "interior.reviewers")
data class ReviewerProperties(val dir: String? = null)

@Configuration
@EnableConfigurationProperties(ReviewerProperties::class)
class ReviewerConfig
