package com.swacademy.interior.shopping.application.port.out

import java.time.Instant

/**
 * 회원들이 최근에 많이 담은 상품 (북마크 + 장바구니). 집계 전용이라 저장소(Repository)가 아니라 조회 포트로 둔다.
 * 한 회원이 같은 상품을 북마크하고 장바구니에도 담으면 한 번으로 센다
 */
fun interface ShoppingPopularityPort {
    /** [from, to) 사이에 담은 회원 수가 많은 상품 순 (같으면 최근에 담긴 순). (상품 ID, 담은 회원 수) */
    fun mostAdded(from: Instant, to: Instant, limit: Int): List<Pair<String, Int>>
}
