package com.swacademy.interior.member.application.port.`in`

import com.swacademy.interior.member.application.port.out.StoredAvatar
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.VerificationPurpose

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

/**
 * 이메일 인증 코드. 가입(SIGN_UP)·이메일 로그인 추가(SIGN_UP)·비밀번호 재설정(PASSWORD_RESET)이 같이 쓴다.
 *  requestCode → (메일로 받은 6자리) verifyCode → 받은 verificationId 로 가입·추가·재설정
 */
interface EmailVerificationUseCase {
    /**
     * 코드를 메일로 보낸다. 같은 이메일에 1분에 한 번, 1시간에 5번까지 (VerificationTooFrequent).
     * 가입: 이미 가입된 이메일이면 EmailAlreadyUsed.
     * 재설정: 가입되지 않은 이메일이면 메일을 보내지 않고 조용히 끝낸다 (가입 여부를 알려 주지 않음)
     */
    fun requestCode(email: String, purpose: VerificationPurpose)

    /** 마지막으로 보낸 코드와 비교. 틀리거나 만료되면 VerificationFailed (5번 틀리면 새 코드 필요). @return verificationId */
    fun verifyCode(email: String, purpose: VerificationPurpose, code: String): String
}

/** 이메일·비밀번호 계정 */
interface EmailAccountUseCase {
    fun signUp(command: EmailSignUpCommand): Member

    /** 틀리면 InvalidCredentials, 5번 연속 틀리면 15분 AccountLocked */
    fun signIn(email: String, password: String): Member

    fun resetPassword(command: PasswordResetCommand)
}

/**
 * 시연 회원을 미리 만들어 둔다. 가입 화면의 이메일 인증만 건너뛸 뿐, 만들어진 회원은 보통 이메일 회원과 같다
 * (이메일·비밀번호로 로그인, 비밀번호 재설정·닉네임 변경·탈퇴 모두 된다). 실행 모듈의 시드 작업만 부른다
 */
interface DemoMemberUseCase {
    /** 그 이메일로 이미 가입돼 있으면 그 회원을 그대로 돌려준다 (비밀번호는 바꾸지 않는다: 여러 번 돌려도 같다) */
    fun register(command: DemoMemberCommand): Member
}

data class DemoMemberCommand(val email: String, val password: String, val nickname: String) {
    override fun toString(): String = "DemoMemberCommand(email=$email, nickname=$nickname)" // 비밀번호는 로그에 남기지 않는다
}

data class EmailSignUpCommand(val verificationId: String, val email: String, val password: String, val nickname: String)

data class PasswordResetCommand(val verificationId: String, val email: String, val newPassword: String)

/**
 * 로그인 방법 연결 (계정 통합). 로그인한 회원이 직접 연결한다. 이메일이 같다고 자동으로 합치지 않는다.
 *  - 이미 다른 회원에 연결된 카카오·구글이면 IdentityInUse. 본인이 확인하면(takeOver) 이 회원으로 옮긴다.
 *    옮긴 뒤 그 회원에게 로그인 방법이 하나도 없으면 그 회원은 탈퇴 처리된다 (보드 등은 합치지 않는다)
 *  - 마지막 남은 로그인 방법은 끊을 수 없다 (LastLoginMethod)
 */
interface LoginMethodUseCase {
    fun loginMethods(memberId: String): LoginMethods

    /** 제공자 확인(토큰·인가 코드)은 웹 어댑터가 끝낸 뒤에 부른다 */
    fun linkSocial(memberId: String, provider: AuthProvider, providerSubject: String, takeOver: Boolean = false)

    fun unlinkSocial(memberId: String, provider: AuthProvider)

    /** 간편 로그인으로 가입한 회원이 이메일·비밀번호 로그인을 추가 */
    fun addEmail(memberId: String, command: AddEmailCommand)
}

data class AddEmailCommand(val verificationId: String, val email: String, val password: String)

/** 회원이 쓸 수 있는 로그인 방법. email 은 이메일 로그인이 있을 때만 */
data class LoginMethods(val email: String?, val socialProviders: List<AuthProvider>)

/** 닉네임 확인 (가입·변경 화면이 입력하는 동안 미리 알려 준다) */
fun interface NicknameCheckUseCase {
    /** @param memberId 로그인한 회원이면 자기 닉네임은 쓸 수 있는 것으로 본다 */
    fun check(nickname: String, memberId: String?): NicknameCheck
}

/** valid: 규칙에 맞는지 (아니면 reason), available: 규칙에 맞고 아무도 안 쓰는지 */
data class NicknameCheck(val valid: Boolean, val available: Boolean, val reason: String?)

/** 로그인한 회원 정보 조회와 변경 */
interface ManageMemberUseCase {
    /** 활동 중인 회원만. 없거나 탈퇴했으면 예외 */
    fun get(memberId: String): Member

    /** 다른 회원이 쓰는 닉네임이면 NicknameTaken */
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

/** 프로필 사진. 올리지 않았거나 지우면 화면이 기본 아이콘(버섯집)을 그린다 */
interface MemberAvatarUseCase {
    /** 새 사진으로 바꾸고 예전 사진은 지운다. 사진으로 읽을 수 없으면 IllegalArgumentException */
    fun change(memberId: String, photo: ByteArray): Member

    /** 기본 아이콘으로 되돌린다 */
    fun reset(memberId: String): Member

    /** 활동 중인 회원의 프로필 사진. 없거나 탈퇴한 회원이면 null */
    fun avatarOf(memberId: String): StoredAvatar?
}
