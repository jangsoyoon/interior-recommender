package com.swacademy.interior.board.application.port.`in`

import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.recommendation.domain.Audience

/**
 * 우리 집 사진: 마이페이지에서 올리는 내 공간 사진과, 그 사진의 집 구경 공개.
 * 사진은 회원의 "우리 집" 보드(나만 보는 아카이브, 없으면 만든다)에 담기고 내 공간에도 저장된다.
 * 집 구경 공개 단위는 사진 한 장이라, 내 공간 사진도 여기서 올리고 내린다
 */
interface HomePhotoUseCase {
    /** 사진을 우리 집 보드에 올리고(분석 요청) 내 공간에 저장한다. replaceSpaceId 를 주면 그 내 공간을 이 사진으로 바꾼다 */
    fun upload(command: UploadHomePhotoCommand): MySpace

    /**
     * 내 공간 사진을 집 구경에 올리거나 내린다. 아직 보드에 없는 사진(결과 화면에서 저장한 것)이면 우리 집 보드에 담아서 올린다.
     * 내 공간이 아닌 사진은 안 된다. @return 바뀌었으면 true
     */
    fun share(memberId: String, analysisId: String, shared: Boolean): Boolean

    /** 이 회원이 집 구경에 올린 사진(분석 번호) */
    fun sharedAnalyses(memberId: String): Set<String>
}

class UploadHomePhotoCommand(
    val memberId: String,
    val photo: PhotoUpload,
    val name: String? = null,
    val space: SpaceType? = null,
    val audience: Audience? = null,
    /** 집 구경에도 올릴지 (기본은 올리지 않는다) */
    val shared: Boolean = false,
    /** 같은 공간 종류가 이미 있어 "교체"를 골랐으면 바꿀 내 공간 */
    val replaceSpaceId: String? = null,
)
