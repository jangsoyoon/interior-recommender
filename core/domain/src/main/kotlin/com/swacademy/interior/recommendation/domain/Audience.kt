package com.swacademy.interior.recommendation.domain

/**
 * 누구를 위한 상품·방인지. 가격대와 달리 나란히 보여 주는 기준이 아니라 거르는 조건이다
 * (어른 침실에 아기방 책장은 "다른 선택지"가 아니라 틀린 추천).
 * 상품 쪽 값은 interior-data 가 상품명으로 후보를 뽑고 LLM 으로 확인해 붙인다. 모르면 ADULT.
 */
enum class Audience {
    ADULT, KIDS, BABY;

    companion object {
        /** "kids", "KIDS", 빈 값 등을 받는다. 모르는 값은 ADULT */
        fun of(value: String?): Audience =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: ADULT
    }
}

/**
 * 방 종류(roomFor)와 상품 대상(audience)의 규칙.
 *  - 어른 방: 어른용만 (아이·아기 상품 제외)
 *  - 아이 방: 아이용 + 어른용(러그·커튼처럼 누구나 쓰는 상품). 아기 상품은 제외. 아이용은 BONUS 만큼 앞세운다
 *  - 아기 방: 아기용 + 어른용. 아이 상품은 제외. 아기용은 BONUS 만큼 앞세운다
 */
object AudiencePolicy {
    /** 방 종류에 맞는 전용 상품에 더하는 점수. 스타일 일치(3)보다 크고 이미지 유사(최대 10)보다 작게 */
    const val BONUS = 5.0

    fun allows(room: Audience, product: Product): Boolean = when (room) {
        Audience.ADULT -> product.audience == Audience.ADULT
        Audience.KIDS -> product.audience != Audience.BABY
        Audience.BABY -> product.audience != Audience.KIDS
    }

    fun adjust(room: Audience, product: Product, breakdown: ScoreBreakdown): ScoreBreakdown {
        if (room == Audience.ADULT || product.audience != room) return breakdown
        val label = if (room == Audience.KIDS) "아이 방용" else "아기 방용"
        return breakdown.with(ScoreComponent(ScoreKind.AUDIENCE, BONUS, label))
    }
}
