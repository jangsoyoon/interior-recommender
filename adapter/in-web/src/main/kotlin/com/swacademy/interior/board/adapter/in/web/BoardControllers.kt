package com.swacademy.interior.board.adapter.`in`.web

import com.swacademy.interior.board.application.port.`in`.BoardSummary
import com.swacademy.interior.board.application.port.`in`.BoardView
import com.swacademy.interior.board.application.port.`in`.CreateBoardCommand
import com.swacademy.interior.board.application.port.`in`.ManageBoardUseCase
import com.swacademy.interior.board.application.port.`in`.PinCommand
import com.swacademy.interior.board.application.port.`in`.PinProductUseCase
import com.swacademy.interior.board.application.port.`in`.ViewBoardUseCase
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.Visibility
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.adapter.`in`.web.ProductSummaryResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.toSummary
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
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

/** 내 보드 (로그인 필요: /api/v1/me 아래) */
@RestController
@RequestMapping("/api/v1/me/boards")
class MyBoardController(
    private val manage: ManageBoardUseCase,
    private val pins: PinProductUseCase,
    private val view: ViewBoardUseCase,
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
}

/** 보드 보기: 공개 보드는 누구나, 비공개 보드는 주인만 (아니면 404) */
@RestController
@RequestMapping("/api/v1/boards")
class BoardController(
    private val view: ViewBoardUseCase,
) {
    @GetMapping("/{boardId}")
    fun board(@AuthenticationPrincipal viewer: MemberPrincipal?, @PathVariable boardId: String): BoardResponse =
        view.board(boardId, viewer?.memberId).toResponse()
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
)

data class BoardSummaryResponse(
    val boardId: String,
    val kind: BoardKind,
    val title: String,
    val visibility: Visibility,
    val pinCount: Int,
    val coverImageUrl: String?,
    val createdAt: Instant,
)

fun BoardView.toResponse() = BoardResponse(
    boardId = board.id,
    kind = board.kind,
    title = board.title,
    visibility = board.visibility,
    editable = editable,
    createdAt = board.createdAt,
    items = products.map { it.toSummary() },
)

fun BoardSummary.toResponse() = BoardSummaryResponse(
    boardId = board.id,
    kind = board.kind,
    title = board.title,
    visibility = board.visibility,
    pinCount = pinCount,
    coverImageUrl = cover?.imageUrl,
    createdAt = board.createdAt,
)
