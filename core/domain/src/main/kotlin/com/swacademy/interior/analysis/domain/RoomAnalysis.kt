package com.swacademy.interior.analysis.domain

import com.swacademy.interior.recommendation.domain.Audience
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
import java.util.Base64
import java.util.UUID

enum class AnalysisStatus { PENDING, PROCESSING, DONE, FAILED }

/** 공간 사진에서 뽑은 속성. 상품 속성과 같은 표준 값 목록을 쓴다 (스타일 15종, 큰 색상, 마감 7종, 소재). */
data class RoomProfile(
    val styles: Set<String> = emptySet(),
    /** 공간의 주된 색 (벽·바닥·큰 가구) */
    val colors: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val materials: Set<String> = emptySet(),
    /** 작은 소품(침구·쿠션·커튼·소품)의 포인트 색. 주된 색만 물으면 빠지는 테라코타·세이지 같은 색 */
    val accentColors: Set<String> = emptySet(),
    /** 사진 속 가구별 속성 (침대는 원목, 스탠드는 메탈처럼) */
    val furniture: List<RoomFurniture> = emptyList(),
)

/**
 * 사진 속 가구 하나.
 * @param category 상품 카탈로그의 품목 이름 (Beds, Nightstands ...). 추천에서 같은 품목 후보와 비교한다
 * @param box 사진 속 위치 [x0, y0, x1, y1] (왼쪽 위 ~ 오른쪽 아래, 0~1). 추구미 사진의 + 버튼용, 모르면 null
 */
data class RoomFurniture(
    val category: String,
    val colors: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val materials: Set<String> = emptySet(),
    val box: List<Double>? = null,
    /** 어느 사진에서 찾았는지: room(지금 방) / mood(분위기 사진). box 는 그 사진 기준. 예전 분석은 null */
    val source: String? = null,
) {
    init {
        require(category.isNotBlank()) { "가구 품목이 비어 있습니다" }
        require(box == null || (box.size == 4 && box.all { it in 0.0..1.0 } && box[0] < box[2] && box[1] < box[3])) {
            "가구 위치는 0~1 사이의 [x0, y0, x1, y1] 이어야 합니다"
        }
    }

    /**
     * 배열 칼럼 한 칸에 담는 한 줄 표현: "Beds|Brown;Beige|Light Wood|Wood|0.1;0.5;0.8;0.95|room".
     * 마지막 칸(어느 사진인지)은 나중에 붙였다. 예전 줄은 5칸이라 source 가 null 로 읽힌다
     * 표준 값 목록에는 | 와 ; 가 없어서 구분자로 쓴다 (JSON 라이브러리나 별도 테이블 없이 저장)
     */
    internal fun encode(): String = listOf(
        category,
        colors.joinToString(";"),
        finishes.joinToString(";"),
        materials.joinToString(";"),
        box?.joinToString(";").orEmpty(),
        source.orEmpty(),
    ).joinToString("|")

    companion object {
        /** 읽을 수 없는 줄은 버린다 (null) */
        internal fun decode(line: String): RoomFurniture? = runCatching {
            val parts = line.split("|")
            fun set(i: Int) = parts.getOrNull(i)?.split(";")?.filter { it.isNotBlank() }?.toSet().orEmpty()
            val box = parts.getOrNull(4)?.takeIf { it.isNotBlank() }?.split(";")?.map { it.toDouble() }
            val source = parts.getOrNull(5)?.takeIf { it.isNotBlank() }
            RoomFurniture(parts[0], set(1), set(2), set(3), box, source)
        }.getOrNull()
    }
}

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

    /** 무슨 공간인지 (거실·침실·다이닝 …). 고르지 않았으면 null */
    @Enumerated(EnumType.STRING)
    @Column(name = "space")
    var space: SpaceType? = null
        protected set

    /** 누가 쓰는 공간인지 (어른·아이·아기). 고르지 않았으면 null */
    @Enumerated(EnumType.STRING)
    @Column(name = "audience")
    var audience: Audience? = null
        protected set

    /** 무슨 공간이고 누가 쓰는지 적는다 (요청할 때, 나중에 "내 공간"에서 고칠 때) */
    fun describe(space: SpaceType?, audience: Audience?) {
        this.space = space
        this.audience = audience
    }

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

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "accent_colors", nullable = false)
    protected var accentColors: Array<String> = emptyArray()

    /** 가구마다 한 줄 (RoomFurniture.encode) */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "furniture", nullable = false)
    protected var furniture: Array<String> = emptyArray()

    /**
     * 공간 사진의 CLIP 이미지 벡터 (상품 이미지 임베딩과 같은 모델·차원, 길이 1로 정규화).
     * float32 리틀엔디안 바이트로 저장한다 (배열 칼럼보다 단순하고 어느 언어에서도 읽기 쉬움)
     */
    @Column(name = "image_embedding")
    protected var imageEmbeddingBytes: ByteArray? = null

    /**
     * 사진 속 가구마다 그 위치(box)를 잘라 만든 CLIP 벡터. furniture 와 같은 순서, 한 칸에 하나 (없으면 빈 문자열).
     * float32 리틀엔디안 바이트를 Base64 로 담는다. 분석 조회 응답(속성)에는 섞지 않는다
     */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "furniture_embeddings", nullable = false)
    protected var furnitureEmbeddings: Array<String> = emptyArray()

    /** "더 찾아 줘"를 했지만 워커가 사진에서 못 찾은 품목 (화면이 기다리지 않고 바로 "못 찾았어요"를 보여 준다) */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "missed_finds", nullable = false)
    protected var missedFinds: Array<String> = emptyArray()

    fun startProcessing() {
        check(status == AnalysisStatus.PENDING) { transitionError("PROCESSING") }
        status = AnalysisStatus.PROCESSING
    }

    /**
     * 워커가 분석을 끝냈을 때. PENDING에서 바로 완료하는 것도 허용 (워커가 시작 알림을 생략한 경우)
     * @param embedding 공간 사진의 이미지 벡터 (없으면 속성만으로 추천)
     * @param furnitureEmbeddings 가구별 잘라낸 사진의 벡터. 비우거나 profile.furniture 와 같은 개수 (가구마다 없으면 null)
     */
    fun complete(
        profile: RoomProfile,
        embedding: FloatArray? = null,
        at: Instant = Instant.now(),
        furnitureEmbeddings: List<FloatArray?> = emptyList(),
    ) {
        check(status == AnalysisStatus.PENDING || status == AnalysisStatus.PROCESSING) { transitionError("DONE") }
        require(embedding == null || isUsable(embedding)) {
            "이미지 벡터가 비어 있거나 숫자가 아닌 값이 있습니다"
        }
        require(furnitureEmbeddings.isEmpty() || furnitureEmbeddings.size == profile.furniture.size) {
            "가구 벡터 개수(${furnitureEmbeddings.size})가 가구 수(${profile.furniture.size})와 다릅니다"
        }
        require(furnitureEmbeddings.all { it == null || isUsable(it) }) { "가구 벡터가 비어 있거나 숫자가 아닌 값이 있습니다" }
        styles = profile.styles.toTypedArray()
        colors = profile.colors.toTypedArray()
        finishes = profile.finishes.toTypedArray()
        materials = profile.materials.toTypedArray()
        accentColors = profile.accentColors.toTypedArray()
        furniture = profile.furniture.map { it.encode() }.toTypedArray()
        imageEmbeddingBytes = embedding?.let { toBytes(it) }
        this.furnitureEmbeddings = furnitureEmbeddings
            .map { v -> v?.let { Base64.getEncoder().encodeToString(toBytes(it)) }.orEmpty() }
            .toTypedArray()
        status = AnalysisStatus.DONE
        completedAt = at
    }

    /**
     * 사용자가 "이 사진에서 ○○도 찾아 줘"라고 해서 워커가 뒤늦게 찾아낸 가구를 덧붙인다 (분석이 끝난 사진에만).
     * 같은 품목이 이미 있으면 덧붙이지 않고 그 자리를 돌려준다.
     * @return 이 가구의 순서 (profile().furniture 의 index. 닮은 상품 찾기에 쓴다)
     */
    fun addFoundPiece(piece: RoomFurniture, embedding: FloatArray?): Int {
        check(isDone()) { "분석이 끝난 사진에만 가구를 더할 수 있습니다: $id" }
        require(embedding == null || isUsable(embedding)) { "가구 벡터가 비어 있거나 숫자가 아닌 값이 있습니다" }
        val existing = furniture.indexOfFirst { RoomFurniture.decode(it)?.category == piece.category }
        if (existing >= 0) return existing
        // 가구 벡터는 가구와 같은 순서·개수로 맞춘다 (예전 분석은 벡터가 비어 있을 수 있다)
        val vectors = Array(furniture.size) { furnitureEmbeddings.getOrElse(it) { "" } }
        furniture += piece.encode()
        furnitureEmbeddings = vectors + embedding?.let { Base64.getEncoder().encodeToString(toBytes(it)) }.orEmpty()
        return furniture.size - 1
    }

    /** 워커가 그 품목을 사진에서 못 찾았다 */
    fun markFindMissed(category: String) {
        if (category !in missedFinds) missedFinds += category
    }

    /** 다시 찾아 달라고 하면 예전 "못 찾음"은 지운다 */
    fun retryFind(category: String) {
        missedFinds = missedFinds.filterNot { it == category }.toTypedArray()
    }

    fun missedFinds(): Set<String> = missedFinds.toSet()

    fun fail(reason: String, at: Instant = Instant.now()) {
        check(status == AnalysisStatus.PENDING || status == AnalysisStatus.PROCESSING) { transitionError("FAILED") }
        failureReason = reason.take(500)
        status = AnalysisStatus.FAILED
        completedAt = at
    }

    fun isDone(): Boolean = status == AnalysisStatus.DONE

    /** 분석이 끝났을 때만 공간 속성이 있다 */
    fun profile(): RoomProfile? =
        if (isDone()) {
            RoomProfile(
                styles.toSet(), colors.toSet(), finishes.toSet(), materials.toSet(),
                accentColors.toSet(), furniture.mapNotNull { RoomFurniture.decode(it) },
            )
        } else {
            null
        }

    /** 분석이 끝났고 워커가 벡터를 보낸 경우에만 있다 */
    fun imageEmbedding(): FloatArray? = if (isDone()) imageEmbeddingBytes?.let { toFloats(it) } else null

    /** index 번째 가구(profile().furniture 순서)를 잘라 만든 벡터. 분석 전이거나 없으면 null */
    fun furnitureEmbedding(index: Int): FloatArray? {
        if (!isDone()) return null
        val encoded = furnitureEmbeddings.getOrNull(index)?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { toFloats(Base64.getDecoder().decode(encoded)) }.getOrNull()
    }

    private fun transitionError(target: String) = "분석 $id: $status 에서 $target 로 바꿀 수 없습니다"

    override fun equals(other: Any?): Boolean = other is RoomAnalysis && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        fun newId(): String = UUID.randomUUID().toString()

        fun request(
            id: String,
            roomPhotoPath: String,
            moodPhotoPath: String?,
            at: Instant = Instant.now(),
            space: SpaceType? = null,
            audience: Audience? = null,
        ) = RoomAnalysis(id, roomPhotoPath, moodPhotoPath, at).also { it.describe(space, audience) }

        private fun isUsable(v: FloatArray): Boolean = v.isNotEmpty() && v.all { it.isFinite() }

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
    class PhotoNotFound(val analysisId: String, kind: String) : RoomAnalysisException("사진을 찾을 수 없습니다: $analysisId ($kind)")
    /** 없거나 다른 회원의 내 공간 (남의 공간이 있는지도 알리지 않게 같은 예외) */
    class SpaceNotFound(val spaceId: String) : RoomAnalysisException("내 공간을 찾을 수 없습니다: $spaceId")
    /** 같은 방(공간 종류 + 쓰는 사람)이 이미 내 공간에 있다. 교체하려면 replaceSpaceId 로 보낸다 */
    class SpaceTaken(val existingSpaceId: String, name: String) : RoomAnalysisException("이미 '$name'이(가) 내 공간에 있어요. 교체하거나 공간 종류·쓰는 사람을 바꿔 주세요")
}
