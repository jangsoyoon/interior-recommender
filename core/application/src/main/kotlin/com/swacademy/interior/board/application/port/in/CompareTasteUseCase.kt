package com.swacademy.interior.board.application.port.`in`

import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.TasteGap

/**
 * 마음에 드는 사진 ↔ 내 공간 비교. 보드는 모아 두는 곳(아카이브)일 뿐이라, 비교는 사진 한 장을 기준으로 한다.
 *  - comparePhoto: 고른 사진 한 장 (내 보드 사진 · 집 구경 사진)
 *  - compareCollected: 사진을 고르지 않았을 때, 내가 모아 둔 스타일 사진들 (도우미에게 "내 취향처럼 꾸미려면?"이라고 물을 때)
 * 볼 수 없는 사진·남의 공간은 없는 것처럼 (BoardException.NotFound·PhotoNotFound / RoomAnalysisException.SpaceNotFound)
 */
interface CompareTasteUseCase {
    fun comparePhoto(command: ComparePhotoCommand): TasteComparison

    fun compareCollected(memberId: String, spaceId: String): TasteComparison
}

/** @param boardId 사진이 붙어 있는 보드 (볼 수 있는 사진인지 확인한다) */
class ComparePhotoCommand(val memberId: String, val boardId: String, val analysisId: String, val spaceId: String)

/**
 * @param photoCount 견준 사진 수 (사진 한 장이면 1)
 * @param gap 견준 결과. 견줄 수 없으면 null 이고 [notReady] 에 까닭
 * @param pendingPhotos 아직 분석 중이라 빠진 사진 수
 */
class TasteComparison(
    val space: MySpace,
    val gap: TasteGap?,
    val pendingPhotos: Int,
    val notReady: NotReady? = null,
) {
    enum class NotReady(val message: String) {
        NO_PHOTOS("견줄 스타일 사진이 없어요. 마음에 드는 사진을 보드에 모아 주세요"),
        PHOTO_ANALYZING("사진을 아직 읽는 중이에요. 잠시 뒤 다시 견줘 볼게요"),
        SPACE_ANALYZING("내 공간 사진을 아직 읽는 중이에요. 잠시 뒤 다시 견줘 볼게요"),
        SAME_PHOTO("내 공간 사진과 같은 사진이에요. 다른 사진과 견줘 주세요"),
    }
}
