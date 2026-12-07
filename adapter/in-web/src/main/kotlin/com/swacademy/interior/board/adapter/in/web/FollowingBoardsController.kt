package com.swacademy.interior.board.adapter.`in`.web

import com.swacademy.interior.board.application.port.`in`.BrowseFollowingUseCase
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 팔로우 피드: 내가 팔로우한 회원들의 공개 보드 (로그인 필요: /api/v1/me 아래) */
@RestController
@RequestMapping("/api/v1/me/following/boards")
class FollowingBoardsController(
    private val following: BrowseFollowingUseCase,
) {
    @GetMapping
    fun boards(
        @AuthenticationPrincipal me: MemberPrincipal,
        @RequestParam(defaultValue = "30") limit: Int,
    ): List<FollowedBoardResponse> =
        following.boards(me.memberId, limit).map {
            FollowedBoardResponse(it.summary.toResponse(), BoardOwnerResponse(it.summary.board.ownerId, it.ownerNickname, following = true))
        }
}

data class FollowedBoardResponse(
    val board: BoardSummaryResponse,
    val owner: BoardOwnerResponse,
)
