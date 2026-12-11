package com.swacademy.interior.board.adapter.`in`.web

import com.swacademy.interior.analysis.domain.PieceSuggestion
import com.swacademy.interior.analysis.domain.TasteTag
import com.swacademy.interior.board.application.port.`in`.ComparePhotoCommand
import com.swacademy.interior.board.application.port.`in`.CompareTasteUseCase
import com.swacademy.interior.board.application.port.`in`.TasteComparison
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 사진 ↔ 내 공간 비교 (보드 사진 창 · 집 구경 사진의 [내 공간과 비교]).
 *  - GET /api/v1/me/taste/compare?boardId=…&analysisId=…&spaceId=… → 잘 맞는 점 · 모자란 점 · 채우면 좋을 품목
 * 견줄 수 없으면(분석 중 등) ready=false 와 까닭을 돌려준다 (오류가 아니라 화면에서 안내할 상태)
 */
@RestController
@RequestMapping("/api/v1/me/taste/compare")
class TasteCompareController(private val taste: CompareTasteUseCase) {

    @GetMapping
    fun compare(
        @AuthenticationPrincipal me: MemberPrincipal,
        @RequestParam boardId: String,
        @RequestParam analysisId: String,
        @RequestParam spaceId: String,
    ): TasteComparisonResponse = taste.comparePhoto(ComparePhotoCommand(me.memberId, boardId, analysisId, spaceId)).toResponse()
}

data class TasteComparisonResponse(
    val spaceId: String,
    val spaceName: String,
    val spaceLabel: String?,
    val ready: Boolean,
    /** 견줄 수 없을 때 화면에 보여 줄 까닭 */
    val message: String?,
    val pendingPhotos: Int,
    val matchPercent: Int,
    val shared: List<TasteTagResponse>,
    val missing: List<TasteTagResponse>,
    val roomOnly: List<TasteTagResponse>,
    val suggestions: List<PieceSuggestionResponse>,
)

/** @param aspect style / color / material */
data class TasteTagResponse(val aspect: String, val value: String, val count: Int)

data class PieceSuggestionResponse(val category: String, val count: Int, val materials: List<String>, val colors: List<String>)

private fun TasteTag.toResponse() = TasteTagResponse(aspect.name.lowercase(), value, count)

private fun PieceSuggestion.toResponse() = PieceSuggestionResponse(category, count, materials, colors)

private fun TasteComparison.toResponse() = TasteComparisonResponse(
    spaceId = space.id,
    spaceName = space.name,
    spaceLabel = space.space?.label,
    ready = gap != null,
    message = notReady?.message,
    pendingPhotos = pendingPhotos,
    matchPercent = gap?.matchPercent ?: 0,
    shared = gap?.shared.orEmpty().map { it.toResponse() },
    missing = gap?.missing.orEmpty().map { it.toResponse() },
    roomOnly = gap?.roomOnly.orEmpty().map { it.toResponse() },
    suggestions = gap?.suggestions.orEmpty().map { it.toResponse() },
)
