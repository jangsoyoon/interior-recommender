package com.swacademy.interior.recommendation.application.port.`in`

import com.swacademy.interior.recommendation.domain.AlternativeDirection
import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ProductSpec

/** 상품 스펙 조회와 "다른 후보" 찾기 (쇼핑 도우미가 쓴다) */
interface ProductSpecUseCase {
    /** 스펙이 있는 상품만 담긴다 */
    fun specsOf(ids: Collection<ProductId>): Map<ProductId, ProductSpec>

    /**
     * 기준 상품과 같은 품목에서 그 방향으로 "숫자로 확인되게" 나은 후보.
     * 기준 상품에 비교할 값이 없으면 comparable = false 와 빈 목록 (도우미는 짐작하지 말고 고객에게 알린다)
     */
    fun alternatives(base: ProductId, direction: AlternativeDirection, limit: Int = 5): Alternatives
}

class Alternatives(
    val base: Product,
    val baseSpec: ProductSpec?,
    val direction: AlternativeDirection,
    val comparable: Boolean,
    val items: List<Alternative>,
)

class Alternative(
    val product: Product,
    val spec: ProductSpec?,
    /** 기준 상품과의 실제 차이 (예: "수납 2 → 4/5, 서랍 1 → 3") */
    val difference: String,
)

/** 상품 설명 글: 상세 보기와, 정해진 속성으로 못 거르는 질문("고양이 있는 집", "좁은 원룸")의 검색 */
interface ProductDescriptionUseCase {
    fun description(id: ProductId): String?

    /** 실제 구매자 리뷰에서 고른 문장들 (상황이 드러난 것, 낮은 별점 포함). 없으면 null */
    fun reviews(id: ProductId): String?

    /** @param query 영어 낱말 (도우미가 고객 말을 영어로 바꿔 넣는다) */
    fun search(query: String, categories: Set<Category> = emptySet(), limit: Int = 6): List<DescribedProduct>
}

/** reviewEvidence: 리뷰에서 찾은 문장 (고객에게 "리뷰: '…'" 로 보여 줄 수 있는 근거) */
class DescribedProduct(val product: Product, val snippet: String, val reviewEvidence: String? = null)
