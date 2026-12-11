package com.swacademy.interior.board.adapter.`in`.web

import com.swacademy.interior.analysis.adapter.`in`.web.RoomAnalysisResponse
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.board.application.port.`in`.AddInspirationPhotoCommand
import com.swacademy.interior.board.application.port.`in`.InspirationPhotoUseCase
import com.swacademy.interior.analysis.adapter.`in`.web.toResponse as toAnalysisResponse
import com.swacademy.interior.board.application.port.`in`.BoardSummary
import com.swacademy.interior.board.application.port.`in`.BoardView
import com.swacademy.interior.board.application.port.`in`.CreateBoardCommand
import com.swacademy.interior.board.application.port.`in`.ManageBoardUseCase
import com.swacademy.interior.board.application.port.`in`.PinCommand
import com.swacademy.interior.board.application.port.`in`.PinProductUseCase
import com.swacademy.interior.board.application.port.`in`.ViewBoardUseCase
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.BoardPhotoKind
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import com.swacademy.interior.recommendation.adapter.`in`.web.ProductSummaryResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.RecommendationResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.toResponse as toItemResponse
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarProductsUseCase
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarInRoomCommand
import com.swacademy.interior.recommendation.application.port.`in`.FindSimilarInRoomUseCase
import com.swacademy.interior.recommendation.domain.Audience
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.RoomPiece
import com.swacademy.interior.recommendation.adapter.`in`.web.toSummary
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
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
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.net.URI
import java.time.Instant
import java.util.concurrent.TimeUnit

/** 내 보드 (로그인 필요: /api/v1/me 아래) */
@RestController
@RequestMapping("/api/v1/me/boards")
class MyBoardController(
    private val manage: ManageBoardUseCase,
    private val pins: PinProductUseCase,
    private val view: ViewBoardUseCase,
    private val photos: InspirationPhotoUseCase,
) {
    @GetMapping
    fun myBoards(@AuthenticationPrincipal me: MemberPrincipal): List<BoardSummaryResponse> =
        view.myBoards(me.memberId).map { it.toResponse() }

    @PostMapping
    fun create(@AuthenticationPrincipal me: MemberPrincipal, @Valid @RequestBody request: CreateBoardRequest): ResponseEntity<BoardResponse> {
        val board = manage.create(CreateBoardCommand(me.memberId, request.kind, request.title))
        return ResponseEntity.status(HttpStatus.CREATED).body(view.board(board.id, me.memberId).toResponse())
    }

    /** 제목·공개 여부 바꾸기. 둘 중 준 것만 바꾼다 */
    @PatchMapping("/{boardId}")
    fun update(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable boardId: String,
        @Valid @RequestBody request: UpdateBoardRequest,
    ): BoardResponse {
        request.title?.let { manage.rename(me.memberId, boardId, it) }
        when (request.visibility) {
            Visibility.PUBLIC -> manage.publish(me.memberId, boardId)
            Visibility.PRIVATE -> manage.hide(me.memberId, boardId)
            null -> Unit
        }
        return view.board(boardId, me.memberId).toResponse()
    }

    @DeleteMapping("/{boardId}")
    fun delete(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable boardId: String): ResponseEntity<Void> {
        manage.delete(me.memberId, boardId)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/{boardId}/pins")
    fun pin(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable boardId: String,
        @Valid @RequestBody request: PinRequest,
    ): PinResponse = PinResponse(pins.pin(PinCommand(me.memberId, boardId, request.itemId, request.analysisId)))

    @DeleteMapping("/{boardId}/pins/{itemId}")
    fun unpin(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable boardId: String,
        @PathVariable itemId: String,
    ): PinResponse = PinResponse(pins.unpin(me.memberId, boardId, itemId))

    /**
     * 추구미 사진 올리기. 위치 정보 등 메타데이터를 지운 뒤 저장하고 분석을 요청한다.
     * 분석은 비동기라 202와 분석 조회 주소를 돌려준다
     */
    @PostMapping("/{boardId}/photos", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun addPhoto(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable boardId: String,
        @RequestPart("photo") photo: MultipartFile,
        /** my_home(실제 집 사진) / style(스타일 사진, 기본) */
        @RequestParam("kind", required = false) kind: String?,
        /** true 면 집 구경에도 올린다 (기본은 나만 보는 아카이브) */
        @RequestParam("shared", defaultValue = "false") shared: Boolean,
    ): ResponseEntity<RoomAnalysisResponse> {
        val upload = PhotoUpload(photo.originalFilename, photo.contentType, photo.bytes)
        val analysis = photos.add(AddInspirationPhotoCommand(me.memberId, boardId, upload, kind = BoardPhotoKind.of(kind), shared = shared))
        return ResponseEntity.accepted()
            .location(URI.create("/api/v1/room-analyses/${analysis.id}"))
            .body(analysis.toAnalysisResponse())
    }

    /** 내가 올린 사진 고치기: 실제 집 사진인지 스타일 사진인지(kind), 집 구경에 올릴지(shared). 보낸 것만 바꾼다 */
    @PatchMapping("/{boardId}/photos/{analysisId}")
    fun markPhoto(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable boardId: String,
        @PathVariable analysisId: String,
        @RequestBody body: MarkPhotoRequest,
    ): PinResponse {
        val kindChanged = body.kind?.let { photos.markPhoto(me.memberId, boardId, analysisId, BoardPhotoKind.of(it)) } ?: false
        val sharedChanged = body.shared?.let { photos.sharePhoto(me.memberId, boardId, analysisId, it) } ?: false
        return PinResponse(kindChanged || sharedChanged)
    }

    @DeleteMapping("/{boardId}/photos/{analysisId}")
    fun removePhoto(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable boardId: String,
        @PathVariable analysisId: String,
    ): PinResponse = PinResponse(photos.remove(me.memberId, boardId, analysisId))
}

/** 보드 보기: 공개 보드는 누구나, 비공개 보드는 주인만 (아니면 404) */
@RestController
@RequestMapping("/api/v1/boards")
class BoardController(
    private val view: ViewBoardUseCase,
    private val photos: InspirationPhotoUseCase,
    private val findSimilar: FindSimilarProductsUseCase,
    private val findSimilarInRoom: FindSimilarInRoomUseCase,
    private val members: MemberDirectoryUseCase,
    private val follows: FollowUseCase,
) {
    /**
     * 추구미 사진 속 가구 하나와 비슷한 상품 (+ 버튼). index 는 분석 결과 furniture 의 순서.
     * 보드 규칙(볼 수 있는 사람, 그 보드의 사진)은 보드 쪽이, 순위는 추천 쪽이 맡는다
     */
    @GetMapping("/{boardId}/photos/{analysisId}/furniture/{index}/similar")
    fun similarToPiece(
        @AuthenticationPrincipal viewer: MemberPrincipal?,
        @PathVariable boardId: String,
        @PathVariable analysisId: String,
        @PathVariable index: Int,
        @RequestParam(defaultValue = "8") limit: Int,
        /** 내 공간 사진의 분석 (사진 ↔ 내 공간 비교의 [찾아보기]). 주면 그 공간 가구와 어울리는 상품을 앞세운다 */
        @RequestParam(required = false) inRoom: String?,
        /** 그 공간을 쓰는 사람: adult / kids / baby */
        @RequestParam(required = false) roomFor: String?,
    ): SimilarProductsResponse {
        val piece = photos.piece(boardId, analysisId, index, viewer?.memberId)
        val f = piece.furniture
        val roomPiece = RoomPiece(Category(f.category), f.colors, f.finishes, f.materials)
        val result = if (inRoom != null) {
            findSimilarInRoom.find(FindSimilarInRoomCommand(roomPiece, piece.image, inRoom, Audience.of(roomFor), limit))
        } else {
            findSimilar.findSimilar(FindSimilarCommand(piece = roomPiece, pieceImage = piece.image, limit = limit))
        }
        return SimilarProductsResponse(
            recommendationId = result.recommendationId,
            modelVersion = result.modelVersion,
            category = result.category.name,
            imageCompared = piece.image != null,
            items = result.items.map { it.toItemResponse() },
        )
    }

    /**
     * 사진에서 품목 하나를 더 찾아 달라 (+ 로 안 찍힌 이불·조명 등). 이미 있으면 그 가구 순서(index)를 바로,
     * 아니면 null 을 주고 워커가 찾는다 (찾으면 분석의 furniture 가 하나 늘어난다. 화면은 분석을 다시 읽는다)
     */
    @PostMapping("/{boardId}/photos/{analysisId}/find")
    fun findInPhoto(
        @AuthenticationPrincipal viewer: MemberPrincipal?,
        @PathVariable boardId: String,
        @PathVariable analysisId: String,
        @Valid @RequestBody body: FindInPhotoRequest,
    ): FindInPhotoResponse = FindInPhotoResponse(photos.findInPhoto(boardId, analysisId, body.category, viewer?.memberId))

    @GetMapping("/{boardId}")
    fun board(@AuthenticationPrincipal viewer: MemberPrincipal?, @PathVariable boardId: String): BoardResponse {
        val board = view.board(boardId, viewer?.memberId)
        // 남의 보드면 주인 닉네임과 팔로우 여부를 붙인다 (탈퇴한 회원이면 붙이지 않음)
        val owner = if (board.editable) null else {
            val ownerId = board.board.ownerId
            members.activeNicknames(listOf(ownerId))[ownerId]?.let {
                BoardOwnerResponse(ownerId, it, follows.isFollowing(viewer?.memberId, ownerId))
            }
        }
        return board.toResponse(owner)
    }

    /**
     * 추구미 사진 파일. 보드를 볼 수 있는 사람에게만, 그 보드에 붙은 사진만 내준다.
     * 비공개로 바뀔 수 있어서 공유 캐시(CDN 등)에는 남기지 않는다 (private)
     */
    @GetMapping("/{boardId}/photos/{analysisId}")
    fun photo(
        @AuthenticationPrincipal viewer: MemberPrincipal?,
        @PathVariable boardId: String,
        @PathVariable analysisId: String,
    ): ResponseEntity<ByteArray> {
        val photo = photos.photo(boardId, analysisId, viewer?.memberId)
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(photo.contentType))
            .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePrivate())
            .body(photo.bytes)
    }
}

data class CreateBoardRequest(
    val kind: BoardKind = BoardKind.HOME,
    @field:NotBlank @field:Size(max = 40)
    val title: String,
)

data class UpdateBoardRequest(
    @field:Size(min = 1, max = 40)
    val title: String? = null,
    val visibility: Visibility? = null,
)

data class PinRequest(
    @field:NotBlank @field:Size(max = 32)
    val itemId: String,
    @field:Size(max = 36)
    val analysisId: String? = null,
)

data class PinResponse(val changed: Boolean)

data class BoardResponse(
    val boardId: String,
    val kind: BoardKind,
    val title: String,
    val visibility: Visibility,
    /** 보는 사람이 주인인지 (화면에서 담기·빼기 버튼을 보여 줄지) */
    val editable: Boolean,
    val createdAt: Instant,
    /** 담은 순서대로 */
    val items: List<ProductSummaryResponse>,
    /** 추구미 사진 (올린 순서대로). 우리 집 보드는 빈 목록 */
    val photos: List<BoardPhotoResponse>,
    /** 보드 주인 (팔로우 버튼용). 남의 보드를 볼 때만 채운다 */
    val owner: BoardOwnerResponse? = null,
)

/** @param following 보는 사람이 이 주인을 팔로우 중인지 (로그인하지 않았으면 false) */
data class BoardOwnerResponse(
    val memberId: String,
    val nickname: String,
    val following: Boolean,
)

data class SimilarProductsResponse(
    val recommendationId: String,
    val modelVersion: String,
    val category: String,
    /** 잘라낸 사진으로 비교했는지 (false면 색·마감·소재만으로 찾은 것: 이 기능 전에 분석한 사진) */
    val imageCompared: Boolean,
    val items: List<RecommendationResponse.ItemResponse>,
)

data class BoardPhotoResponse(
    val analysisId: String,
    /** 사진 주소. 올린 사진은 우리 서버(보드 공개 여부를 따른다), 외부 사진은 원본 주소 */
    val url: String,
    val addedAt: Instant,
    /** 외부 사진의 출처 (예: Unsplash 작가). 직접 올린 사진이면 null */
    val credit: PhotoCreditResponse? = null,
    /** MY_HOME(실제 집 사진) / STYLE */
    val photoKind: BoardPhotoKind = BoardPhotoKind.STYLE,
    /** 다른 보드에서 저장해 온 사진이면 true (사진 종류를 바꿀 수 없다) */
    val saved: Boolean = false,
    /** 집 구경에 올렸으면 true */
    val shared: Boolean = false,
)

data class MarkPhotoRequest(val kind: String? = null, val shared: Boolean? = null)

data class PhotoCreditResponse(val authorName: String, val authorUrl: String, val pageUrl: String)

data class BoardSummaryResponse(
    val boardId: String,
    val kind: BoardKind,
    val title: String,
    val visibility: Visibility,
    val pinCount: Int,
    val photoCount: Int,
    val coverImageUrl: String?,
    val createdAt: Instant,
)

fun BoardView.toResponse(owner: BoardOwnerResponse? = null) = BoardResponse(
    boardId = board.id,
    kind = board.kind,
    title = board.title,
    visibility = board.visibility,
    editable = editable,
    createdAt = board.createdAt,
    items = products.map { it.toSummary() },
    photos = photos.map { p ->
        val credit = p.credit()
        BoardPhotoResponse(
            p.analysisId,
            credit?.sourceUrl ?: photoUrl(board.id, p.analysisId),
            p.addedAt,
            credit?.let { PhotoCreditResponse(it.authorName, it.authorUrl, it.pageUrl) },
            p.kind,
            p.isSaved(),
            p.shared,
        )
    },
    owner = owner,
)

private fun photoUrl(boardId: String, analysisId: String) = "/api/v1/boards/$boardId/photos/$analysisId"

fun BoardSummary.toResponse() = BoardSummaryResponse(
    boardId = board.id,
    kind = board.kind,
    title = board.title,
    visibility = board.visibility,
    pinCount = pinCount,
    photoCount = photoCount,
    // 추구미 보드는 내가 올린 사진이 대표, 없으면 담은 상품
    coverImageUrl = coverPhotoId?.let { id -> board.photos().firstOrNull { it.analysisId == id }?.credit()?.sourceUrl ?: photoUrl(board.id, id) }
        ?: cover?.imageUrl,
    createdAt = board.createdAt,
)

data class FindInPhotoRequest(@field:NotBlank @field:Size(max = 40) val category: String)

/** index: 이미 사진에 있어 바로 쓸 수 있는 가구 순서. null 이면 찾는 중 */
data class FindInPhotoResponse(val index: Int?)
