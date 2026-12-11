package com.swacademy.interior.board.adapter.`in`.web

import com.swacademy.interior.board.application.port.`in`.BrowsePublicBoardsUseCase
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 집구경: 공개 보드 목록 (로그인 없이 볼 수 있다) */
@RestController
@RequestMapping("/api/v1/boards")
class PublicBoardsController(
    private val publicBoards: BrowsePublicBoardsUseCase,
) {
    @GetMapping
    fun boards(@RequestParam(defaultValue = "30") limit: Int): List<PublicBoardResponse> =
        publicBoards.recent(limit).map {
            PublicBoardResponse(it.summary.toResponse(), it.ownerNickname)
        }
}

data class PublicBoardResponse(
    val board: BoardSummaryResponse,
    val ownerNickname: String,
)
