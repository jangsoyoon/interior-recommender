package com.swacademy.interior.curation.adapter.`in`.web

import com.swacademy.interior.curation.application.port.`in`.CurateCommand
import com.swacademy.interior.curation.application.port.`in`.CuratedLookView
import com.swacademy.interior.curation.application.port.`in`.HomeTourCuratorUseCase
import com.swacademy.interior.member.adapter.`in`.web.MemberPrincipal
import com.swacademy.interior.recommendation.adapter.`in`.web.ProductSummaryResponse
import com.swacademy.interior.recommendation.adapter.`in`.web.toSummary
import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/**
 * 집구경 큐레이터가 꾸민 방
 *  GET  /api/v1/looks          최근에 꾸민 방
 *  GET  /api/v1/looks/{id}     방 하나
 *  POST /api/v1/looks { theme } 새 방 꾸미기 (에이전트가 찾고 고르는 데 20~40초)
 */
@RestController
@RequestMapping("/api/v1/looks")
class CuratedLookController(
    private val curator: HomeTourCuratorUseCase,
) {
    @GetMapping
    fun looks(): List<CuratedLookResponse> = curator.looks().map { it.toResponse() }

    @GetMapping("/{lookId}")
    fun look(@PathVariable lookId: String): CuratedLookResponse = curator.look(lookId).toResponse()

    @PostMapping
    fun curate(
        @AuthenticationPrincipal principal: MemberPrincipal?,
        @Valid @RequestBody body: CurateRequest,
    ): CuratedLookResponse = curator.curate(CurateCommand(body.theme, principal?.memberId)).toResponse()
}

data class CurateRequest(@field:Size(min = 1, max = 60) val theme: String)

data class CuratedLookResponse(
    val lookId: String,
    val theme: String,
    val title: String,
    val story: String,
    val createdAt: Instant,
    val items: List<CuratedItemResponse>,
)

data class CuratedItemResponse(
    val itemId: String,
    /** 큐레이터의 한 줄 설명 */
    val note: String,
    /** 지금 카탈로그 정보. 빠졌으면 null */
    val product: ProductSummaryResponse?,
)

private fun CuratedLookView.toResponse() = CuratedLookResponse(
    lookId = look.id,
    theme = look.theme,
    title = look.title,
    story = look.story,
    createdAt = look.createdAt,
    items = look.items().map { CuratedItemResponse(it.itemId, it.note, products[it.itemId]?.toSummary()) },
)
