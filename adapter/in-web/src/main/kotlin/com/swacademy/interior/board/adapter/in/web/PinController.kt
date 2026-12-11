package com.swacademy.interior.board.adapter.`in`.web

import com.swacademy.interior.board.domain.BoardPhotoKind
import com.swacademy.interior.board.application.port.`in`.InspirationPhotoUseCase
import com.swacademy.interior.board.application.port.`in`.Pin
import com.swacademy.interior.board.application.port.`in`.PinFeedUseCase
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/**
 * 집구경 핀 (사진 한 장씩, 로그인 없이 볼 수 있다)
 *  GET /api/v1/pins?sort=popular|recent&limit=   피드
 *  GET /api/v1/pins/{boardId}/{analysisId}       핀 하나 + 올린 사람의 다른 사진
 */
@RestController
@RequestMapping("/api/v1/pins")
class PinController(
    private val feed: PinFeedUseCase,
) {
    @GetMapping
    fun pins(
        @RequestParam(defaultValue = "recent") sort: String,
        @RequestParam(defaultValue = "60") limit: Int,
    ): List<PinItemResponse> =
        (if (sort == "popular") feed.popular(limit) else feed.recent(limit)).map { it.toResponse() }

    @GetMapping("/{boardId}/{analysisId}")
    fun pin(
        @AuthenticationPrincipal viewer: MemberPrincipal?,
        @PathVariable boardId: String,
        @PathVariable analysisId: String,
    ): PinItemDetailResponse {
        val detail = feed.pin(boardId, analysisId, viewer?.memberId)
        return PinItemDetailResponse(
            pin = detail.pin.toResponse(),
            following = detail.following,
            mine = detail.mine,
            moreFromOwner = detail.moreFromOwner.map { it.toResponse() },
        )
    }

    /** 비슷한 분위기의 사진 (핀 화면이 먼저 뜬 뒤 따로 불러간다) */
    @GetMapping("/{boardId}/{analysisId}/similar")
    fun similar(
        @AuthenticationPrincipal viewer: MemberPrincipal?,
        @PathVariable boardId: String,
        @PathVariable analysisId: String,
    ): List<PinItemResponse> = feed.similar(boardId, analysisId, viewer?.memberId).map { it.toResponse() }
}

/** 한 사람이 공개 보드에 올린 사진 모아 보기 (집구경에서 이름을 누르면): GET /api/v1/members/{memberId}/pins */
@RestController
@RequestMapping("/api/v1/members")
class MemberPinsController(
    private val feed: PinFeedUseCase,
) {
    @GetMapping("/{memberId}/pins")
    fun pins(
        @AuthenticationPrincipal viewer: MemberPrincipal?,
        @PathVariable memberId: String,
    ): MemberPinsResponse {
        val found = feed.ofMember(memberId, viewer?.memberId)
        return MemberPinsResponse(found.memberId, found.nickname, found.following, found.mine, found.pins.map { it.toResponse() })
    }
}

/** 보드 사진이 다른 보드에 저장된 수 (보드 화면의 "저장 N"): GET /api/v1/boards/{boardId}/saves */
@RestController
@RequestMapping("/api/v1/boards")
class BoardSavesController(
    private val feed: PinFeedUseCase,
) {
    @GetMapping("/{boardId}/saves")
    fun saves(
        @AuthenticationPrincipal viewer: MemberPrincipal?,
        @PathVariable boardId: String,
    ): BoardSavesResponse {
        val saves = feed.boardSaves(boardId, viewer?.memberId)
        return BoardSavesResponse(saves.total, saves.byPhoto)
    }
}

data class BoardSavesResponse(val total: Int, val byPhoto: Map<String, Int>)

/** 내 추구미 보드에 담긴 사진 번호들 (피드 카드의 "저장됨"): GET /api/v1/me/saved-photos */
@RestController
@RequestMapping("/api/v1/me/saved-photos")
class MySavedPhotosController(
    private val feed: PinFeedUseCase,
    private val photos: InspirationPhotoUseCase,
) {
    @GetMapping
    fun saved(@AuthenticationPrincipal me: MemberPrincipal): List<String> = feed.savedBy(me.memberId).toList()

    /** 저장 해제 ("저장됨"을 다시 누르면): 내 보드들에 저장해 둔 그 사진을 모두 뺀다 */
    @DeleteMapping("/{analysisId}")
    fun unsave(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable analysisId: String): UnsavePinResponse =
        UnsavePinResponse(photos.unsave(me.memberId, analysisId))
}

data class UnsavePinResponse(val removedFrom: Int)

/** 핀을 내 추구미 보드에 저장 (핀터레스트의 "저장") */
@RestController
@RequestMapping("/api/v1/me/boards")
class SavePinController(
    private val photos: InspirationPhotoUseCase,
) {
    @PostMapping("/{boardId}/saved-photos")
    fun save(
        @AuthenticationPrincipal me: MemberPrincipal,
        @PathVariable boardId: String,
        @Valid @RequestBody body: SavePinRequest,
    ): SavePinResponse = SavePinResponse(photos.save(me.memberId, boardId, body.sourceBoardId, body.analysisId))
}

data class SavePinRequest(
    @field:NotBlank val sourceBoardId: String,
    @field:NotBlank val analysisId: String,
)

data class SavePinResponse(val saved: Boolean)

data class MemberPinsResponse(
    val memberId: String,
    val nickname: String,
    val following: Boolean,
    val mine: Boolean,
    val pins: List<PinItemResponse>,
)

data class PinItemResponse(
    val boardId: String,
    val boardTitle: String,
    val analysisId: String,
    /** 외부 사진(Unsplash)은 원본 주소, 직접 올린 사진은 보드 사진 API */
    val imageUrl: String,
    val credit: PhotoCreditResponse?,
    val owner: PinItemOwnerResponse,
    val saveCount: Int,
    val addedAt: Instant,
    /** MY_HOME 이면 올린 사람의 실제 집 사진 (집 구경에서 "실제 집" 표시) */
    val photoKind: BoardPhotoKind = BoardPhotoKind.STYLE,
)

data class PinItemOwnerResponse(val memberId: String, val nickname: String)

data class PinItemDetailResponse(
    val pin: PinItemResponse,
    val following: Boolean,
    val mine: Boolean,
    val moreFromOwner: List<PinItemResponse>,
)

private fun Pin.toResponse(): PinItemResponse {
    val credit = photo.credit()
    return PinItemResponse(
        boardId = boardId,
        boardTitle = boardTitle,
        analysisId = photo.analysisId,
        imageUrl = credit?.sourceUrl ?: "/api/v1/boards/$boardId/photos/${photo.analysisId}",
        credit = credit?.let { PhotoCreditResponse(it.authorName, it.authorUrl, it.pageUrl) },
        owner = PinItemOwnerResponse(ownerId, ownerNickname),
        saveCount = saveCount,
        addedAt = photo.addedAt,
        photoKind = photo.kind,
    )
}
