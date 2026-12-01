package com.swacademy.interior.analysis.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.UUID

enum class AnalysisStatus { PENDING, PROCESSING, DONE, FAILED }

/** 공간 사진에서 뽑은 속성. 상품 속성과 같은 표준 값 목록을 쓴다 (스타일 15종, 큰 색상, 마감 7종, 소재). */
data class RoomProfile(
    val styles: Set<String> = emptySet(),
    val colors: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val materials: Set<String> = emptySet(),
)

/**
 * 공간 사진 분석 작업. 도메인 엔티티와 JPA 엔티티를 통합한다 (어노테이션은 메타데이터).
 * 상태는 도메인 메서드로만 바뀐다: PENDING → PROCESSING → DONE / FAILED
 */
@Entity
@Table(name = "room_analysis")
class RoomAnalysis private constructor(
    @Id
    @Column(name = "analysis_id")
    val id: String,

    @Column(name = "room_photo_path", nullable = false)
    val roomPhotoPath: String,

    @Column(name = "mood_photo_path")
    val moodPhotoPath: String?,

    @Column(name = "requested_at", nullable = false)
    val requestedAt: Instant,
) {
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: AnalysisStatus = AnalysisStatus.PENDING
        protected set

    @Column(name = "failure_reason")
    var failureReason: String? = null
        protected set

    @Column(name = "completed_at")
    var completedAt: Instant? = null
        protected set

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "styles", nullable = false)
    protected var styles: Array<String> = emptyArray()

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "colors", nullable = false)
    protected var colors: Array<String> = emptyArray()

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "finishes", nullable = false)
    protected var finishes: Array<String> = emptyArray()

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "materials", nullable = false)
    protected var materials: Array<String> = emptyArray()

    /**
     * 공간 사진의 CLIP 이미지 벡터 (상품 이미지 임베딩과 같은 모델·차원, 길이 1로 정규화).
     * float32 리틀엔디안 바이트로 저장한다 (배열 칼럼보다 단순하고 어느 언어에서도 읽기 쉬움)
     */
    @Column(name = "image_embedding")
    protected var imageEmbeddingBytes: ByteArray? = null

    fun startProcessing() {
        check(status == AnalysisStatus.PENDING) { transitionError("PROCESSING") }
        status = AnalysisStatus.PROCESSING
    }

    /**
     * 워커가 분석을 끝냈을 때. PENDING에서 바로 완료하는 것도 허용 (워커가 시작 알림을 생략한 경우)
     * @param embedding 공간 사진의 이미지 벡터 (없으면 속성만으로 추천)
     */
    fun complete(profile: RoomProfile, embedding: FloatArray? = null, at: Instant = Instant.now()) {
        check(status == AnalysisStatus.PENDING || status == AnalysisStatus.PROCESSING) { transitionError("DONE") }
        require(embedding == null || (embedding.isNotEmpty() && embedding.all { it.isFinite() })) {
            "이미지 벡터가 비어 있거나 숫자가 아닌 값이 있습니다"
        }
        styles = profile.styles.toTypedArray()
        colors = profile.colors.toTypedArray()
        finishes = profile.finishes.toTypedArray()
        materials = profile.materials.toTypedArray()
        imageEmbeddingBytes = embedding?.let { toBytes(it) }
        status = AnalysisStatus.DONE
        completedAt = at
    }

    fun fail(reason: String, at: Instant = Instant.now()) {
        check(status == AnalysisStatus.PENDING || status == AnalysisStatus.PROCESSING) { transitionError("FAILED") }
        failureReason = reason.take(500)
        status = AnalysisStatus.FAILED
        completedAt = at
    }

    fun isDone(): Boolean = status == AnalysisStatus.DONE

    /** 분석이 끝났을 때만 공간 속성이 있다 */
    fun profile(): RoomProfile? =
        if (isDone()) RoomProfile(styles.toSet(), colors.toSet(), finishes.toSet(), materials.toSet()) else null

    /** 분석이 끝났고 워커가 벡터를 보낸 경우에만 있다 */
    fun imageEmbedding(): FloatArray? = if (isDone()) imageEmbeddingBytes?.let { toFloats(it) } else null

    private fun transitionError(target: String) = "분석 $id: $status 에서 $target 로 바꿀 수 없습니다"

    override fun equals(other: Any?): Boolean = other is RoomAnalysis && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        fun newId(): String = UUID.randomUUID().toString()

        fun request(id: String, roomPhotoPath: String, moodPhotoPath: String?, at: Instant = Instant.now()) =
            RoomAnalysis(id, roomPhotoPath, moodPhotoPath, at)

        private fun toBytes(v: FloatArray): ByteArray =
            ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putFloat(it) } }.array()

        private fun toFloats(b: ByteArray): FloatArray =
            FloatArray(b.size / 4).also { ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
    }
}

/** 공간 분석 도메인의 예외. 웹 어댑터가 ProblemDetail로 바꾼다. */
sealed class RoomAnalysisException(message: String) : RuntimeException(message) {
    class NotFound(val analysisId: String) : RoomAnalysisException("분석을 찾을 수 없습니다: $analysisId")
    class InvalidPhoto(reason: String) : RoomAnalysisException(reason)
}
