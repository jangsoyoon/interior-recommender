package com.swacademy.interior.curation.application.port.`in`

import com.swacademy.interior.curation.domain.CuratedLook
import com.swacademy.interior.recommendation.domain.Product

/**
 * 집구경 큐레이터: 주제(예: "원목 내추럴 침실")를 주면 에이전트가 카탈로그에서 중심 가구를 고르고,
 * 어울리는 조합을 살펴 한 방을 꾸며 제목·이야기·상품별 한 줄 설명과 함께 저장한다
 */
interface HomeTourCuratorUseCase {
    /** 모델이 꺼져 있으면 AssistantException.Unavailable, 방을 꾸미지 못하면 AssistantException.Failed */
    fun curate(command: CurateCommand): CuratedLookView

    /** 최근에 꾸민 방 (집구경 첫 화면) */
    fun looks(): List<CuratedLookView>

    /** 없으면 CurationException.NotFound */
    fun look(lookId: String): CuratedLookView
}

class CurateCommand(theme: String, val memberId: String? = null) {
    val theme: String = theme.trim()

    init {
        require(this.theme.isNotEmpty() && this.theme.length <= CuratedLook.THEME_MAX) { "주제는 1~${CuratedLook.THEME_MAX}자여야 합니다" }
    }
}

/** 꾸민 방 + 상품들의 지금 카탈로그 정보 (사진·가격). 카탈로그에서 빠진 상품은 products 에 없다 */
class CuratedLookView(val look: CuratedLook, val products: Map<String, Product>)

sealed class CurationException(message: String) : RuntimeException(message) {
    class NotFound(lookId: String) : CurationException("꾸민 방을 찾을 수 없어요: $lookId")
}
