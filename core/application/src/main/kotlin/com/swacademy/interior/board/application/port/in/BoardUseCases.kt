package com.swacademy.interior.board.application.port.`in`

import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.board.domain.PhotoCredit
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardPhoto
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.recommendation.domain.Product

/** 내 보드 만들기·바꾸기 (주인만) */
interface ManageBoardUseCase {
    fun create(command: CreateBoardCommand): Board

    fun rename(memberId: String, boardId: String, title: String): Board

    /** 공개로 바꾸면 다른 회원이 볼 수 있다 (다른 집 구경 피드는 다음 단계) */
    fun publish(memberId: String, boardId: String): Board

    fun hide(memberId: String, boardId: String): Board

    fun delete(memberId: String, boardId: String)
}

data class CreateBoardCommand(
    val memberId: String,
    val kind: BoardKind,
    val title: String,
)

/** 보드에 상품 담기·빼기 (주인만) */
interface PinProductUseCase {
    /** @return 새로 담았으면 true, 이미 담겨 있었으면 false */
    fun pin(command: PinCommand): Boolean

    /** @return 실제로 뺐으면 true */
    fun unpin(memberId: String, boardId: String, itemId: String): Boolean
}

data class PinCommand(
    val memberId: String,
    val boardId: String,
    val itemId: String,
    /** 어떤 공간 분석 화면에서 담았는지 (선택) */
    val analysisId: String? = null,
)

/**
 * 추구미 사진 올리기·빼기·보기.
 * 올린 사진은 공간 분석으로 넘겨서(스타일·색·가구 위치) 나중에 "비슷한 상품 찾기"에 쓴다.
 * 사진 파일은 저장할 때 위치 정보를 포함한 메타데이터를 모두 지운다.
 */
interface InspirationPhotoUseCase {
    /** 내 추구미 보드에 사진을 올리고 분석을 요청한다 */
    fun add(command: AddInspirationPhotoCommand): RoomAnalysis

    /** @return 실제로 뺐으면 true */
    fun remove(memberId: String, boardId: String, analysisId: String): Boolean

    /** 보드를 볼 수 있는 사람에게만, 그 보드에 붙은 사진만 내준다 */
    fun photo(boardId: String, analysisId: String, viewerId: String?): StoredPhoto

    /**
     * 사진 속 index 번째 가구 (분석 결과의 furniture 순서). "+ 비슷한 상품"의 기준이 된다.
     * 사진과 같은 규칙: 보드를 볼 수 있는 사람에게만, 그 보드에 붙은 사진만
     */
    fun piece(boardId: String, analysisId: String, index: Int, viewerId: String?): PhotoPiece
}

/** 사진 속 가구와, 그 위치를 잘라 만든 이미지 벡터 (없으면 null: 이 기능 전에 분석한 사진 등) */
class PhotoPiece(
    val furniture: RoomFurniture,
    val image: FloatArray?,
)

class AddInspirationPhotoCommand(
    val memberId: String,
    val boardId: String,
    val photo: PhotoUpload,
    /** 외부 사진이면 출처 (시드 보드의 Unsplash 사진). 화면은 원본 주소로 보여 준다 */
    val credit: PhotoCredit? = null,
)

/** 보드 보기. 비공개 보드는 주인만 */
interface ViewBoardUseCase {
    /** 내 보드 목록 (최근에 만든 순) */
    fun myBoards(memberId: String): List<BoardSummary>

    /** @param viewerId 로그인하지 않았으면 null */
    fun board(boardId: String, viewerId: String?): BoardView

    /** 내 모든 보드에 저장한 상품 번호, 최근에 저장한 순 (같은 상품은 한 번만). 추천의 취향 반영에 쓴다 */
    fun recentlySaved(memberId: String, limit: Int): List<String>
}

/** 보드와 담은 상품 (담은 순서대로). 카탈로그에서 사라진 상품은 빠진다 */
class BoardView(
    val board: Board,
    val products: List<Product>,
    val editable: Boolean,
    /** 추구미 사진 (올린 순서대로) */
    val photos: List<BoardPhoto> = emptyList(),
)

class BoardSummary(
    val board: Board,
    val pinCount: Int,
    /** 목록에서 보여 줄 대표 사진 (가장 최근에 담은 상품) */
    val cover: Product?,
    val photoCount: Int = 0,
    /** 추구미 보드의 대표 사진 (가장 최근에 올린 사진의 분석 번호) */
    val coverPhotoId: String? = null,
)
