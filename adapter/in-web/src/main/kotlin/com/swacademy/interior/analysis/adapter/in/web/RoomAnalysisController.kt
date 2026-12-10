package com.swacademy.interior.analysis.adapter.`in`.web

import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.GetRoomPhotoUseCase
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.`in`.RecordRoomAnalysisResultUseCase
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisCommand
import com.swacademy.interior.analysis.application.port.`in`.RequestRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.analysis.domain.RoomProfile
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.net.URI
import java.time.Instant
import java.util.concurrent.TimeUnit

/** 사용자용: 공간 사진 분석 요청과 상태 조회 */
@RestController
@RequestMapping("/api/v1/room-analyses")
class RoomAnalysisController(
    private val requestRoomAnalysis: RequestRoomAnalysisUseCase,
    private val getRoomAnalysis: GetRoomAnalysisUseCase,
    private val getRoomPhoto: GetRoomPhotoUseCase,
) {
    /** 분석은 워커가 비동기로 처리하므로 202 Accepted와 조회 주소(Location)를 돌려준다 */
    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun request(
        @RequestPart("roomPhoto") roomPhoto: MultipartFile,
        @RequestPart("moodPhoto", required = false) moodPhoto: MultipartFile?,
    ): ResponseEntity<RoomAnalysisResponse> {
        val analysis = requestRoomAnalysis.request(
            RequestRoomAnalysisCommand(roomPhoto = roomPhoto.toUpload(), moodPhoto = moodPhoto?.toUpload())
        )
        return ResponseEntity.accepted()
            .location(URI.create("/api/v1/room-analyses/${analysis.id}"))
            .body(analysis.toResponse())
    }

    @GetMapping("/{analysisId}")
    fun get(@PathVariable analysisId: String): RoomAnalysisResponse = getRoomAnalysis.get(analysisId).toResponse()

    /**
     * 올린 사진 파일 (kind = room | mood). 결과 화면을 새로고침해도 사진을 다시 그리려고.
     * 분석 id(추측할 수 없는 UUID)를 아는 사람에게만 보인다. 공유 캐시(CDN 등)에는 남기지 않는다 (private)
     */
    @GetMapping("/{analysisId}/photos/{kind}")
    fun photo(@PathVariable analysisId: String, @PathVariable kind: String): ResponseEntity<ByteArray> {
        val photoKind = PhotoKind.entries.firstOrNull { it.fileStem == kind }
            ?: throw RoomAnalysisException.PhotoNotFound(analysisId, kind)
        val photo = getRoomPhoto.photo(analysisId, photoKind)
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(photo.contentType))
            .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePrivate())
            .body(photo.bytes)
    }

    private fun MultipartFile.toUpload() = PhotoUpload(originalFilename, contentType, bytes)
}

/**
 * 워커용 내부 API: 분석 시작·완료·실패 알림.
 * 상태 변경을 백엔드 한 곳(도메인 메서드)으로 모으기 위해, 워커는 DB에 직접 쓰지 않고 이 API를 호출한다.
 * 운영에서는 외부에 열지 않는다 (내부망 또는 토큰 인증 필요).
 */
@RestController
@RequestMapping("/internal/room-analyses")
class RoomAnalysisWorkerController(
    private val recordResult: RecordRoomAnalysisResultUseCase,
) {
    @PostMapping("/{analysisId}/processing")
    fun processing(@PathVariable analysisId: String): ResponseEntity<Unit> {
        recordResult.markProcessing(analysisId)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/{analysisId}/result")
    fun result(@PathVariable analysisId: String, @RequestBody profile: RoomProfileRequest): ResponseEntity<Unit> {
        val furniture = profile.usableFurniture()
        recordResult.complete(
            analysisId,
            profile.toDomain(furniture.map { it.first }),
            profile.embedding?.toFloatArray(),
            furniture.map { it.second }.takeIf { pieces -> pieces.any { it != null } }.orEmpty(),
        )
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/{analysisId}/failure")
    fun failure(@PathVariable analysisId: String, @Valid @RequestBody body: FailureRequest): ResponseEntity<Unit> {
        recordResult.fail(analysisId, body.reason)
        return ResponseEntity.noContent().build()
    }
}

data class RoomProfileRequest(
    val styles: Set<String> = emptySet(),
    val colors: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val materials: Set<String> = emptySet(),
    /** 작은 소품의 포인트 색 */
    val accentColors: Set<String> = emptySet(),
    /** 사진 속 가구별 속성 */
    val furniture: List<FurnitureRequest> = emptyList(),
    /** 공간 사진의 CLIP 벡터 (선택). 상품 이미지 임베딩과 같은 모델·차원 */
    val embedding: List<Float>? = null,
) {
    /**
     * 가구 하나가 잘못돼 있어도(위치 범위 등) 나머지 분석 결과는 살린다.
     * 가구와 그 가구의 벡터를 쌍으로 걸러서 순서가 어긋나지 않게 한다
     */
    fun usableFurniture(): List<Pair<RoomFurniture, FloatArray?>> =
        furniture.mapNotNull { f -> runCatching { f.toDomain() to f.embedding?.takeIf { it.isNotEmpty() }?.toFloatArray() }.getOrNull() }

    fun toDomain(pieces: List<RoomFurniture> = usableFurniture().map { it.first }) =
        RoomProfile(styles, colors, finishes, materials, accentColors, pieces)
}

data class FurnitureRequest(
    val category: String = "",
    val colors: Set<String> = emptySet(),
    val finishes: Set<String> = emptySet(),
    val materials: Set<String> = emptySet(),
    val box: List<Double>? = null,
    /** 이 가구 위치(box)를 잘라 만든 CLIP 벡터 (선택). 추구미 사진의 "+ 비슷한 상품"에 쓴다 */
    val embedding: List<Float>? = null,
    /** room(지금 방) / mood(분위기 사진). 워커가 붙인다 */
    val source: String? = null,
) {
    fun toDomain() = RoomFurniture(category, colors, finishes, materials, box, source?.takeIf { it in SOURCES })

    companion object {
        val SOURCES = setOf("room", "mood")
    }
}

data class FailureRequest(@field:NotBlank val reason: String)

data class RoomAnalysisResponse(
    val analysisId: String,
    val status: String,
    val profile: RoomProfile?,
    val failureReason: String?,
    /** 분위기(추구미) 사진을 함께 올렸는지. 웹이 사진 칸을 그릴지 정한다 */
    val hasMoodPhoto: Boolean,
    val requestedAt: Instant,
    val completedAt: Instant?,
)

fun RoomAnalysis.toResponse() = RoomAnalysisResponse(
    analysisId = id,
    status = status.name,
    profile = profile(),
    failureReason = failureReason,
    hasMoodPhoto = moodPhotoPath != null,
    requestedAt = requestedAt,
    completedAt = completedAt,
)
