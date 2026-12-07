package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 팔로우 (로그인 필요: /api/v1/me 아래).
 * PUT 은 여러 번 불러도 결과가 같아서(멱등) 팔로우에 쓴다
 */
@RestController
@RequestMapping("/api/v1/me/follows")
class FollowController(
    private val follows: FollowUseCase,
) {
    @GetMapping
    fun following(@AuthenticationPrincipal me: MemberPrincipal): List<FollowedMemberResponse> =
        follows.following(me.memberId).map { FollowedMemberResponse(it.id, it.nickname) }

    @PutMapping("/{memberId}")
    fun follow(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable memberId: String): FollowResponse =
        FollowResponse(following = true, changed = follows.follow(me.memberId, memberId))

    @DeleteMapping("/{memberId}")
    fun unfollow(@AuthenticationPrincipal me: MemberPrincipal, @PathVariable memberId: String): FollowResponse =
        FollowResponse(following = false, changed = follows.unfollow(me.memberId, memberId))
}

data class FollowedMemberResponse(val memberId: String, val nickname: String)

/** @param changed 이번 요청으로 바뀌었는지 (이미 팔로우 중이었으면 false) */
data class FollowResponse(val following: Boolean, val changed: Boolean)
