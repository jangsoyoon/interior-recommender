package com.swacademy.interior.board.adapter.`in`.web

import com.swacademy.interior.board.application.port.`in`.BrowseHomesUseCase
import com.swacademy.interior.board.application.port.`in`.HomeCard
import com.swacademy.interior.board.application.port.`in`.HomeFeed
import com.swacademy.interior.board.application.port.`in`.HomeFeedCommand
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.HomeFeedMode
import com.swacademy.interior.board.domain.HomeLook
import com.swacademy.interior.board.domain.LookDifference
import com.swacademy.interior.board.domain.SpaceType
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 다른 집 구경 피드. 로그인하지 않아도 볼 수 있다 (공개 보드만).
 * GET /api/v1/homes?analysisId=...&mode=similar|different|one-step&limit=20
 */
@RestController
@RequestMapping("/api/v1/homes")
class HomeFeedController(
    private val browse: BrowseHomesUseCase,
    private val follows: FollowUseCase,
) {
    @GetMapping
    fun feed(
        @AuthenticationPrincipal viewer: MemberPrincipal?,
        @RequestParam analysisId: String,
        @RequestParam(defaultValue = "similar") mode: String,
        @RequestParam(defaultValue = "20") limit: Int,
    ): HomeFeedResponse {
        val feed = browse.feed(HomeFeedCommand(analysisId, modeOf(mode), viewer?.memberId, limit))
        val following = viewer?.let { v -> follows.following(v.memberId).map { it.id }.toSet() }.orEmpty()
        return feed.toResponse(following)
    }

    private fun modeOf(value: String): HomeFeedMode = when (value.lowercase()) {
        "similar" -> HomeFeedMode.SIMILAR
        "different" -> HomeFeedMode.DIFFERENT
        "one-step" -> HomeFeedMode.ONE_STEP
        else -> throw IllegalArgumentException("mode는 similar, different, one-step 중 하나여야 합니다")
    }
}

data class HomeFeedResponse(
    val modelVersion: String,
    val mode: String,
    val mine: LookResponse,
    val homes: List<HomeResponse>,
)

data class LookResponse(
    val space: SpaceType?,
    val styles: Set<String>,
    val palette: Set<String>,
)

/**
 * @param photoUrl 추구미 보드의 사진만 (우리 집 보드는 null: 실제 방 사진이라 내보내지 않는다)
 * @param newStyles 이 집에만 있는 스타일, newColors 이 집에만 있는 색 (화면에서 강조)
 */
data class HomeResponse(
    val boardId: String,
    val title: String,
    val owner: BoardOwnerResponse,
    val kind: BoardKind,
    val photoUrl: String?,
    val look: LookResponse,
    val difference: LookDifference,
    val newStyles: Set<String>,
    val newColors: Set<String>,
    val similarity: Double,
)

private fun HomeLook.toResponse() = LookResponse(space, styles, palette)

private fun HomeCard.toResponse(following: Set<String>) = HomeResponse(
    boardId = board.id,
    title = board.title,
    owner = BoardOwnerResponse(board.ownerId, ownerNickname, board.ownerId in following),
    kind = board.kind,
    photoUrl = photoAnalysisId?.let { "/api/v1/boards/${board.id}/photos/$it" },
    look = look.toResponse(),
    difference = comparison.difference,
    newStyles = comparison.newStyles,
    newColors = comparison.newColors,
    similarity = comparison.similarity,
)

private fun HomeFeed.toResponse(following: Set<String>) = HomeFeedResponse(
    modelVersion = modelVersion,
    mode = mode.name.lowercase().replace('_', '-'),
    mine = mine.toResponse(),
    homes = homes.map { it.toResponse(following) },
)
