package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.BrandProfile

/** 브랜드 페이지 머리: 브랜드 소개 (카탈로그 데이터로 만든다) */
interface BrandProfileUseCase {
    /** 카탈로그에 없는 브랜드면 null */
    fun profileOf(brand: String): BrandProfile?
}
