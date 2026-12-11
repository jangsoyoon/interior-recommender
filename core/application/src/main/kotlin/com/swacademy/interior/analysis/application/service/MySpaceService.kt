package com.swacademy.interior.analysis.application.service

import com.swacademy.interior.analysis.application.port.`in`.EditMySpaceCommand
import com.swacademy.interior.analysis.application.port.`in`.MySpaceUseCase
import com.swacademy.interior.analysis.application.port.`in`.SaveMySpaceCommand
import com.swacademy.interior.analysis.application.port.out.MySpaceRepository
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.recommendation.domain.Audience
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class MySpaceService(
    private val spaces: MySpaceRepository,
    private val analyses: RoomAnalysisRepository,
    private val photoStorage: PhotoStoragePort,
) : MySpaceUseCase {

    override fun save(command: SaveMySpaceCommand): MySpace {
        val analysis = analyses.findById(command.analysisId) ?: throw RoomAnalysisException.NotFound(command.analysisId)
        // 교체: 바꿀 내 공간이 내 것인지 먼저 확인한다 (남의 것이면 아무것도 저장하지 않게)
        val replaced = command.replaceSpaceId?.let { own(command.memberId, it) }?.takeIf { it.analysisId != command.analysisId }
        val existing = spaces.findByMemberIdAndAnalysisId(command.memberId, command.analysisId)
        val space = command.space ?: analysis.space
        val audience = command.audience ?: analysis.audience
        // 같은 방이 이미 있으면 막는다 (교체로 고른 공간과 이 분석의 공간 자신은 빼고). 아무것도 바꾸기 전에 확인한다
        ensureNoSameRoom(command.memberId, space, audience, except = setOfNotNull(existing?.id, replaced?.id))
        // 저장하면서 공간 종류를 골랐으면 분석에도 적는다 (추천이 그 공간 기준으로)
        if (command.space != null || command.audience != null) analysis.describe(space, audience)
        val saved = if (existing != null) {
            existing.describe(analysis.space, analysis.audience)
            if (!command.name.isNullOrBlank()) existing.rename(command.name)
            existing
        } else {
            spaces.save(MySpace.save(command.memberId, analysis, command.name))
        }
        replaced?.let { spaces.delete(it) }
        return saved
    }

    @Transactional(readOnly = true)
    override fun list(memberId: String): List<MySpace> = spaces.findByMemberIdOrderBySavedAtDesc(memberId)

    @Transactional(readOnly = true)
    override fun ofAnalysis(memberId: String, analysisId: String): MySpace? =
        spaces.findByMemberIdAndAnalysisId(memberId, analysisId)

    override fun edit(command: EditMySpaceCommand): MySpace {
        val space = own(command.memberId, command.spaceId)
        ensureNoSameRoom(command.memberId, command.space, command.audience, except = setOf(space.id))
        space.describe(command.space, command.audience)
        // 이름을 안 보냈으면 그대로, 빈 이름이면 공간 종류 이름으로
        command.name?.let { space.rename(it) }
        analyses.findById(space.analysisId)?.describe(command.space, command.audience)
        return space
    }

    override fun delete(memberId: String, spaceId: String) {
        spaces.delete(own(memberId, spaceId))
    }

    @Transactional(readOnly = true)
    override fun photo(memberId: String, spaceId: String): StoredPhoto {
        val space = own(memberId, spaceId)
        val analysis: RoomAnalysis = analyses.findById(space.analysisId) ?: throw RoomAnalysisException.SpaceNotFound(spaceId)
        return photoStorage.read(analysis.roomPhotoPath) ?: throw RoomAnalysisException.PhotoNotFound(analysis.id, "room")
    }

    /** 같은 방(공간 종류 + 쓰는 사람)이 이미 내 공간에 있으면 SpaceTaken */
    private fun ensureNoSameRoom(memberId: String, space: SpaceType?, audience: Audience?, except: Set<String>) {
        spaces.findByMemberIdOrderBySavedAtDesc(memberId)
            .firstOrNull { it.id !in except && it.isSameRoomAs(space, audience) }
            ?.let { throw RoomAnalysisException.SpaceTaken(it.id, it.name) }
    }

    private fun own(memberId: String, spaceId: String): MySpace =
        spaces.findById(spaceId)?.takeIf { it.belongsTo(memberId) } ?: throw RoomAnalysisException.SpaceNotFound(spaceId)
}
