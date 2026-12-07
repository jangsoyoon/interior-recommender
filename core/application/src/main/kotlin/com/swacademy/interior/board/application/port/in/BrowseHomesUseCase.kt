package com.swacademy.interior.board.application.port.`in`

import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.HomeFeedMode
import com.swacademy.interior.board.domain.HomeLook
import com.swacademy.interior.board.domain.LookComparison

/**
 * 다른 집 구경. 공개된 보드 중에서 내 공간 사진과 비교해 고른다.
 *  - 비슷한 집 / 분위기가 아예 다른 집 / 한 가지만 다른 집
 * 남의 집 사진은 추구미 보드의 사진만 내보낸다. 우리 집 보드에 연결된 공간 사진은 비교에만 쓰고 보여 주지 않는다.
 */
interface BrowseHomesUseCase {
    fun feed(command: HomeFeedCommand): HomeFeed
}

/**
 * @param analysisId 비교 기준이 되는 내 공간 사진의 분석 (분석이 끝나 있어야 한다)
 * @param viewerId 로그인했으면 내 보드는 빼고 보여 준다
 */
class HomeFeedCommand(
    val analysisId: String,
    val mode: HomeFeedMode = HomeFeedMode.SIMILAR,
    val viewerId: String? = null,
    val limit: Int = 20,
) {
    init {
        require(analysisId.isNotBlank()) { "기준 공간 분석이 비어 있습니다" }
        require(limit in 1..50) { "limit은 1~50 사이여야 합니다" }
    }
}

class HomeFeed(
    val mine: HomeLook,
    val mode: HomeFeedMode,
    val homes: List<HomeCard>,
    /** 피드 규칙 버전 + 모드. 행동 기록에 남겨 모드별 저장·팔로우를 나눠 본다 */
    val modelVersion: String,
)

/**
 * @param photoAnalysisId 화면에 보여 줄 사진 (추구미 보드의 사진만, 우리 집 보드는 null)
 */
class HomeCard(
    val board: Board,
    /** 보드 주인 닉네임 (활동 중인 회원만 피드에 나온다) */
    val ownerNickname: String,
    val look: HomeLook,
    val comparison: LookComparison,
    val photoAnalysisId: String?,
)
