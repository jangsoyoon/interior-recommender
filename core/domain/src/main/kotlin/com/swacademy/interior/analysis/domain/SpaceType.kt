package com.swacademy.interior.analysis.domain

/**
 * 사진 속 공간이 무슨 공간인지 (고객이 고른다). 추천할 품목의 범위와 "내 공간" 분류에 쓴다
 */
enum class SpaceType(val label: String) {
    LIVING("거실"),
    BEDROOM("침실"),
    DINING("다이닝·주방"),
    WORKSPACE("서재·작업실"),
    OTHER("기타");

    companion object {
        /** "living", "LIVING" 등을 받는다. 비었거나 모르는 값이면 null (고르지 않음) */
        fun of(value: String?): SpaceType? = entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
    }
}
