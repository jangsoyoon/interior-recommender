package com.swacademy.interior.analysis.application.port.`in`

import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.recommendation.domain.Audience

/**
 * 내 공간: 결과 화면의 [내 공간에 저장], 보드에 올린 실제 집 사진의 [내 공간에도 저장]으로 모으고,
 * 마이페이지에서 공간 종류별로 보고 이름·공간 종류·쓰는 사람을 고친다.
 * 다른 회원의 내 공간은 없는 것처럼 다룬다 (RoomAnalysisException.SpaceNotFound)
 */
interface MySpaceUseCase {
    /** 같은 분석을 다시 저장하면 새로 만들지 않고 이름·정보만 고친다 */
    /** 같은 방(공간 종류 + 쓰는 사람)이 이미 있으면 RoomAnalysisException.SpaceTaken. 바꾸려면 replaceSpaceId 로 교체 */
    fun save(command: SaveMySpaceCommand): MySpace

    /** 최근에 저장한 순 */
    fun list(memberId: String): List<MySpace>

    /** 이 분석을 저장해 두었으면 그 내 공간 (결과 화면의 "저장됨" 표시) */
    fun ofAnalysis(memberId: String, analysisId: String): MySpace?

    /** 이름·공간 종류·쓰는 사람을 고친다. 공간 종류·쓰는 사람은 분석에도 적어 추천이 따라간다. 다른 공간과 같은 방이 되면 SpaceTaken */
    fun edit(command: EditMySpaceCommand): MySpace

    /** 내 공간에서만 뺀다 (분석 결과·사진은 그대로) */
    fun delete(memberId: String, spaceId: String)

    /** 내 공간 사진 (주인만). 보드에 붙은 사진이어도 주인에게는 보여 준다 */
    fun photo(memberId: String, spaceId: String): StoredPhoto
}

class SaveMySpaceCommand(
    val memberId: String,
    val analysisId: String,
    /** 비우면 "우리 집 침실"처럼 */
    val name: String? = null,
    /** 주면 분석의 공간 종류도 이 값으로 고친다 */
    val space: SpaceType? = null,
    val audience: Audience? = null,
    /** 같은 공간 종류가 이미 있어 "교체"를 골랐으면, 새로 저장한 뒤 이 내 공간을 뺀다 (내 것만) */
    val replaceSpaceId: String? = null,
)

class EditMySpaceCommand(
    val memberId: String,
    val spaceId: String,
    val name: String?,
    val space: SpaceType?,
    val audience: Audience?,
)
