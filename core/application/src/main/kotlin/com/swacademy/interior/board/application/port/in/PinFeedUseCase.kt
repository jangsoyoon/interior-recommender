package com.swacademy.interior.board.application.port.`in`

import com.swacademy.interior.board.domain.BoardPhoto

/**
 * 집구경 핀 피드 (핀터레스트처럼 보드가 아니라 사진 한 장씩).
 * 공개 추구미 보드에 처음 올라온 사진만 핀이 된다 (저장해 간 사진은 같은 핀으로 센다)
 */
interface PinFeedUseCase {
    /** 많이 저장된 순 (같으면 최근에 올라온 순) */
    fun popular(limit: Int): List<Pin>

    /** 최근에 올라온 순 */
    fun recent(limit: Int): List<Pin>

    /**
     * 핀 하나 + 올린 사람 정보 + 그 사람의 다른 사진. 볼 수 없는 보드·없는 사진이면 BoardException.NotFound / PhotoNotFound.
     * 비슷한 사진은 오래 걸려서 여기서 계산하지 않는다 (similar 로 따로)
     */
    fun pin(boardId: String, analysisId: String, viewerId: String?): PinDetail

    /** 분위기가 비슷한 다른 사람들의 핀 (사진 벡터 유사도, 없으면 스타일·색·소재 겹침). 볼 수 없는 핀이면 pin 과 같은 예외 */
    fun similar(boardId: String, analysisId: String, viewerId: String?): List<Pin>

    /** 한 사람이 공개 보드에 올린 사진 전부 (최근순). 없거나 탈퇴한 회원이면 BoardException.MemberNotFound */
    fun ofMember(memberId: String, viewerId: String?): MemberPins

    /**
     * 보드에 내가 처음 올린 사진들이 다른 보드에 몇 번 저장됐는지 (사진별 + 합계).
     * 남에게서 저장해 온 사진은 세지 않는다. 볼 수 없는 보드면 BoardException.NotFound
     */
    fun boardSaves(boardId: String, viewerId: String?): BoardSaves

    /** 이 회원의 추구미 보드에 들어 있는 사진(analysisId) 전부: 피드에서 "저장됨"을 보여 주려고 */
    fun savedBy(memberId: String): Set<String>
}

class BoardSaves(
    val boardId: String,
    /** 사진(analysisId)별 저장 수. 한 번도 저장되지 않은 사진은 빠진다 */
    val byPhoto: Map<String, Int>,
) {
    val total: Int get() = byPhoto.values.sum()
}

class MemberPins(
    val memberId: String,
    val nickname: String,
    val following: Boolean,
    val mine: Boolean,
    val pins: List<Pin>,
)

class Pin(
    val boardId: String,
    val boardTitle: String,
    val photo: BoardPhoto,
    val ownerId: String,
    val ownerNickname: String,
    /** 다른 보드에 저장된 수 */
    val saveCount: Int,
)

class PinDetail(
    val pin: Pin,
    /** 로그인한 사람이 올린 사람을 팔로우 중인지 */
    val following: Boolean,
    /** 내가 올린 사진인지 (내 사진이면 팔로우 버튼을 감춘다) */
    val mine: Boolean,
    /** 같은 사람이 공개 보드에 올린 다른 사진 */
    val moreFromOwner: List<Pin>,
)
