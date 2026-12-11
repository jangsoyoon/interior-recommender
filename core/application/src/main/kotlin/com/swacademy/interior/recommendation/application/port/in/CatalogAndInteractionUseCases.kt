package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.CatalogSort
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.InteractionEvent
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.PriceRange
import com.swacademy.interior.recommendation.domain.ProductId
import java.time.LocalDate
import java.time.ZoneOffset

/** 화면에서 기준 상품을 고르기 위한 카탈로그 조회 */
interface BrowseCatalogUseCase {
    fun search(query: SearchProductsQuery): List<Product>

    /** 상품 하나 (상세 화면). 없으면 RecommendationException.ProductNotFound */
    fun product(id: ProductId): Product

    /** 기준 상품으로 고를 수 있는 품목 목록 (식탁, 의자, 식기 ...) */
    fun anchorCategories(): List<Category>
}

/**
 * 목록 화면의 "전체 N개": 검색과 같은 조건(품목·가격·검색어·브랜드·태그)에 맞는 상품 수.
 * 정렬·쪽은 개수와 상관없어 SearchProductsQuery 의 limit·offset·sort 는 보지 않는다
 */
interface CountProductsUseCase {
    fun count(query: SearchProductsQuery): Long
}

data class SearchProductsQuery(
    val keyword: String? = null,
    /** 이 품목들 중에서 (비우면 모든 품목). 화면의 큰 분류(예: 침구 = 이불·커버·퀼트…)를 한 번에 찾는다 */
    val categories: Set<Category> = emptySet(),
    val limit: Int = 20,
    /** 앞에서 건너뛸 개수 (다음 쪽) */
    val offset: Int = 0,
    val price: PriceRange = PriceRange.ANY,
    /** 추천순(기본)은 회원 취향으로, 비로그인이거나 취향이 없으면 인기순과 같다 */
    val sort: CatalogSort = CatalogSort.RECOMMENDED,
    /** 추천순에 쓸 로그인 회원 */
    val memberId: String? = null,
    /** 브랜드 페이지: 이 브랜드의 상품만 */
    val brand: String? = null,
    /** 태그 페이지: 스타일·마감·색상·소재 태그가 이것인 상품만 (?tag=Contemporary) */
    val tag: String? = null,
) {
    init {
        require(limit in 1..100) { "limit은 1~100 사이여야 합니다" }
        require(offset in 0..MAX_OFFSET) { "offset은 0~$MAX_OFFSET 사이여야 합니다" }
        require(categories.size <= MAX_CATEGORIES) { "품목은 ${MAX_CATEGORIES}개까지 고를 수 있습니다" }
        require(keyword == null || keyword.length <= 100) { "검색어가 너무 깁니다" }
        require(brand == null || brand.length <= 100) { "브랜드 이름이 너무 깁니다" }
        require(tag == null || tag.length <= 60) { "태그 이름이 너무 깁니다" }
    }

    companion object {
        const val MAX_OFFSET = 10_000
        const val MAX_CATEGORIES = 30
    }
}

/** 추천에 대한 사용자 행동(노출·클릭·저장)을 기록한다. 재학습 고리의 시작점 */
interface RecordInteractionsUseCase {
    /** @return 새로 저장된 개수 (이미 받은 eventId는 다시 저장하지 않음) */
    fun record(events: List<InteractionEvent>): Int
}

/**
 * 행동 기록을 하루 단위로 내보낸다 (팀 공통 약속 ③: logs/{도메인}/{yyyy-mm-dd}.jsonl).
 * 재학습 배치가 이걸 받아 SPiKE 입력으로 바꾼다.
 */
interface ExportInteractionsUseCase {
    fun exportDay(query: ExportDayQuery): List<InteractionEvent>
}

/** 하루는 UTC 기준 (약속 ③의 occurredAt이 UTC) */
data class ExportDayQuery(val day: LocalDate) {
    fun from() = day.atStartOfDay().toInstant(ZoneOffset.UTC)
    fun to() = day.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)
}
