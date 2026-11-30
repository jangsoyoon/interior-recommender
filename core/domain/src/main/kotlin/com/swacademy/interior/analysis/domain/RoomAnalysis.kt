package com.swacademy.interior.analysis.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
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

    fun startProcessing() {
        check(status == AnalysisStatus.PENDING) { transitionError("PROCESSING") }
        status = AnalysisStatus.PROCESSING
    }

    /** 워커가 분석을 끝냈을 때. PENDING에서 바로 완료하는 것도 허용 (워커가 시작 알림을 생략한 경우) */
    fun complete(profile: RoomProfile, at: Instant = Instant.now()) {
        check(status == AnalysisStatus.PENDING || status == AnalysisStatus.PROCESSING) { transitionError("DONE") }
        styles = profile.styles.toTypedArray()
        colors = profile.colors.toTypedArray()
        finishes = profile.finishes.toTypedArray()
        materials = profile.materials.toTypedArray()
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

    private fun transitionError(target: String) = "분석 $id: $status 에서 $target 로 바꿀 수 없습니다"

    override fun equals(other: Any?): Boolean = other is RoomAnalysis && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        fun newId(): String = UUID.randomUUID().toString()

        fun request(id: String, roomPhotoPath: String, moodPhotoPath: String?, at: Instant = Instant.now()) =
            RoomAnalysis(id, roomPhotoPath, moodPhotoPath, at)
    }
}

/** 공간 분석 도메인의 예외. 웹 어댑터가 ProblemDetail로 바꾼다. */
sealed class RoomAnalysisException(message: String) : RuntimeException(message) {
    class NotFound(val analysisId: String) : RoomAnalysisException("분석을 찾을 수 없습니다: $analysisId")
    class InvalidPhoto(reason: String) : RoomAnalysisException(reason)
}
