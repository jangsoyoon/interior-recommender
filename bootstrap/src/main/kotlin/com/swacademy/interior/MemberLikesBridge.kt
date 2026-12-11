package com.swacademy.interior

import com.swacademy.interior.recommendation.application.port.out.MemberLikesPort
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.shopping.application.port.`in`.LikedProductsUseCase
import org.springframework.stereotype.Component

/**
 * 쇼핑(북마크·장바구니) → 추천(recommendation) 연결.
 * 추천은 "회원이 좋아한 상품"만 알면 되고 북마크·장바구니를 모른다. 이 클래스가 쇼핑 쪽 UseCase로 목록을 읽어 넘긴다.
 * (보드는 이제 추구미 사진만 모으므로 상품 취향은 북마크·장바구니에서 읽는다.
 *  RoomContextBridge 와 같은 이유로, 두 맥락을 모두 아는 실행 모듈에 둔다)
 */
@Component
class MemberLikesBridge(
    private val liked: LikedProductsUseCase,
) : MemberLikesPort {
    override fun recentlyLiked(memberId: String, limit: Int): List<ProductId> =
        liked.recentlyLiked(memberId, limit).map(::ProductId)
}
