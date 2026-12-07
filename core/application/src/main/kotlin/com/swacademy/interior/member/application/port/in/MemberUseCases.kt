package com.swacademy.interior.member.application.port.`in`

import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member

/**
 * 간편 로그인을 마친 사람을 회원으로 맞는다. 처음이면 가입, 이미 있으면 그 회원.
 * 제공자 인증(카카오·구글 토큰 확인)은 웹 어댑터가 끝낸 뒤에 부른다.
 */
interface SignInUseCase {
    fun signIn(command: SignInCommand): Member
}

data class SignInCommand(
    val provider: AuthProvider,
    val providerSubject: String,
    val nicknameFromProvider: String?,
)

/** 로그인한 회원 정보 조회와 변경 */
interface ManageMemberUseCase {
    /** 활동 중인 회원만. 없거나 탈퇴했으면 예외 */
    fun get(memberId: String): Member

    fun rename(memberId: String, nickname: String): Member

    fun withdraw(memberId: String)
}

/**
 * 로그인 전 가명 ID(u_xxxx)를 회원에 연결한다. 로그인 전에 남긴 행동 기록을 같은 사람으로 묶기 위해서.
 * @return 이번에 새로 연결했으면 true. 이미 이 회원에 연결돼 있거나 다른 회원의 것이면 false
 */
interface LinkAnonymousHistoryUseCase {
    fun link(memberId: String, anonymousId: String): Boolean
}

/** 다른 회원 이름 보여 주기 (다른 집 구경 카드, 남의 보드 화면). 활동 중인 회원만 담는다: 탈퇴한 회원의 보드는 보여 주지 않는다 */
fun interface MemberDirectoryUseCase {
    /** @return 회원 번호 → 닉네임. 없거나 탈퇴한 회원은 빠진다 */
    fun activeNicknames(memberIds: Collection<String>): Map<String, String>
}

/** 팔로우. 팔로우한 회원의 공개 보드를 "팔로우" 피드에서 모아 본다 */
interface FollowUseCase {
    /** @return 새로 팔로우했으면 true, 이미 팔로우 중이면 false */
    fun follow(followerId: String, followeeId: String): Boolean

    /** @return 실제로 끊었으면 true */
    fun unfollow(followerId: String, followeeId: String): Boolean

    /** 로그인하지 않았으면(followerId null) false */
    fun isFollowing(followerId: String?, followeeId: String): Boolean

    /** 내가 팔로우한 회원, 최근에 팔로우한 순. 탈퇴한 회원은 빠진다 */
    fun following(followerId: String): List<Member>
}
