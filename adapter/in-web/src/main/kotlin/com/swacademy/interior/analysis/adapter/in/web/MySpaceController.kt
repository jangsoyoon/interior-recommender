package com.swacademy.interior.analysis.adapter.`in`.web

import com.swacademy.interior.analysis.application.port.`in`.EditMySpaceCommand
import com.swacademy.interior.analysis.application.port.`in`.MySpaceUseCase
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.board.application.port.`in`.HomePhotoUseCase
import com.swacademy.interior.board.application.port.`in`.UploadHomePhotoCommand
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.multipart.MultipartFile
import com.swacademy.interior.analysis.application.port.`in`.SaveMySpaceCommand
import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.domain.Audience
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * 내 공간 (로그인 필요: /api/v1/me 아래).
 *  - 결과 화면 [내 공간에 저장] → POST
 *  - 결과 화면의 "저장됨" 표시 → GET /by-analysis/{analysisId}
 *  - 마이페이지 목록·고치기·빼기 → GET / PATCH / DELETE
 *  - 사진은 주인에게만 → GET /{spaceId}/photo (보드에 붙은 사진이어도)
 */
@RestController
@RequestMapping("/api/v1/me/spaces")
class MySpaceController(
    private val mySpaces: MySpaceUseCase,
    private val homePhotos: HomePhotoUseCase,
) {
    @GetMapping
    fun list(@AuthenticationPrincipal me: MemberPrincipal): List<MySpaceResponse> {
        val shared = homePhotos.sharedAnalyses(me.memberId)
        return mySpaces.list(me.memberId).map { it.toResponse(it.analysisId in shared) }
    }

    /**
     * 마이페이지에서 바로 공간 사진 올리기: 우리 집 보드에 담고(분석 요청) 내 공간에 저장한다.
     * shared = true 면 집 구경에도 올린다. replaceSpaceId 를 주면 그 내 공간을 이 사진으로 바꾼다
     */
    @PostMapping("/photo", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun upload(
        @AuthenticationPrincipal me: MemberPrincipal,
        @RequestPart("photo") photo: MultipartFile,
        @RequestParam("name", required = false) name: String?,
        @RequestParam("space", required = false) space: String?,
        @RequestParam("roomFor", required = false) roomFor: String?,
        @RequestParam("shared", defaultValue = "false") shared: Boolean,
        @RequestParam("replaceSpaceId", required = false) replaceSpaceId: String?,
    ): MySpaceResponse {
        val saved = homePhotos.upload(
            UploadHomePhotoCommand(
                memberId = me.memberId,
                photo = PhotoUpload(photo.originalFilename, photo.contentType, photo.bytes),
                name = name?.take(MySpace.MAX_NAME),
                space = SpaceType.of(space),
                audience = roomFor?.takeIf { it.isNotBlank() }?.let(Audience::of),
                shared = shared,
                replaceSpaceId = replaceSpaceId?.takeIf { it.isNotBlank() },
            )
        )
        return saved.toResponse(shared)
    }

    /** 내 공간 사진을 집 구경에 올리거나 내린다 */
    @PatchMapping("/{spaceId}/shared")
    fun share(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable spaceId: String,
        @RequestBody body: ShareSpaceRequest,
    ): MySpaceResponse {
        val space = mySpaces.list(me.memberId).firstOrNull { it.id == spaceId } ?: throw RoomAnalysisException.SpaceNotFound(spaceId)
        homePhotos.share(me.memberId, space.analysisId, body.shared)
        return space.toResponse(body.shared)
    }

    @GetMapping("/by-analysis/{analysisId}")
    fun ofAnalysis(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable analysisId: String): SavedSpaceResponse =
        SavedSpaceResponse(mySpaces.ofAnalysis(me.memberId, analysisId)?.let { it.toResponse(it.analysisId in homePhotos.sharedAnalyses(me.memberId)) })

    @PostMapping
    fun save(@AuthenticationPrincipal me: MemberPrincipal, @Valid @RequestBody body: SaveMySpaceRequest): MySpaceResponse =
        mySpaces.save(
            SaveMySpaceCommand(
                memberId = me.memberId,
                analysisId = body.analysisId,
                name = body.name,
                space = SpaceType.of(body.space),
                audience = body.roomFor?.takeIf { it.isNotBlank() }?.let(Audience::of),
                replaceSpaceId = body.replaceSpaceId?.takeIf { it.isNotBlank() },
            )
        ).let { it.toResponse(it.analysisId in homePhotos.sharedAnalyses(me.memberId)) }

    @PatchMapping("/{spaceId}")
    fun edit(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable spaceId: String,
        @Valid @RequestBody body: EditMySpaceRequest,
    ): MySpaceResponse =
        mySpaces.edit(
            EditMySpaceCommand(
                memberId = me.memberId,
                spaceId = spaceId,
                name = body.name,
                space = SpaceType.of(body.space),
                audience = body.roomFor?.takeIf { it.isNotBlank() }?.let(Audience::of),
            )
        ).let { it.toResponse(it.analysisId in homePhotos.sharedAnalyses(me.memberId)) }

    @DeleteMapping("/{spaceId}")
    fun delete(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable spaceId: String): ResponseEntity<Void> {
        mySpaces.delete(me.memberId, spaceId)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/{spaceId}/photo")
    fun photo(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable spaceId: String): ResponseEntity<ByteArray> {
        val photo = mySpaces.photo(me.memberId, spaceId)
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(photo.contentType))
            .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePrivate())
            .body(photo.bytes)
    }
}

data class SaveMySpaceRequest(
    @field:NotBlank val analysisId: String,
    @field:Size(max = MySpace.MAX_NAME) val name: String? = null,
    /** living / bedroom / dining / workspace / other */
    val space: String? = null,
    /** adult / kids / baby */
    val roomFor: String? = null,
    /** 같은 공간 종류가 이미 있어 교체할 내 공간 */
    val replaceSpaceId: String? = null,
)

data class ShareSpaceRequest(val shared: Boolean)

data class EditMySpaceRequest(
    @field:Size(max = MySpace.MAX_NAME) val name: String? = null,
    val space: String? = null,
    val roomFor: String? = null,
)

data class MySpaceResponse(
    val spaceId: String,
    val analysisId: String,
    val name: String,
    /** LIVING … (모르면 null) */
    val space: String?,
    val spaceLabel: String?,
    /** adult / kids / baby (모르면 null) */
    val roomFor: String?,
    val savedAt: Instant,
    /** 주인만 볼 수 있는 사진 주소 */
    val photoUrl: String,
    /** 집 구경에 올렸는지 */
    val shared: Boolean = false,
)

data class SavedSpaceResponse(val space: MySpaceResponse?)

fun MySpace.toResponse(shared: Boolean = false) = MySpaceResponse(
    spaceId = id,
    analysisId = analysisId,
    name = name,
    space = space?.name,
    spaceLabel = space?.label,
    roomFor = audience?.name?.lowercase(),
    savedAt = savedAt,
    photoUrl = "/api/v1/me/spaces/$id/photo",
    shared = shared,
)
