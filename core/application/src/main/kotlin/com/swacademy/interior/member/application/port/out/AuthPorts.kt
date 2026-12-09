package com.swacademy.interior.member.application.port.out

import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.VerificationPurpose

/** 비밀번호·인증 코드를 되돌릴 수 없게 바꾸고 비교한다 (BCrypt). 원문은 저장하지 않는다 */
interface SecretHasherPort {
    fun hash(raw: String): String

    fun matches(raw: String, hash: String): Boolean
}

/** 인증 코드 메일 발송. 보내지 못하면 MailDeliveryFailed (코드 저장도 함께 취소된다) */
fun interface VerificationMailPort {
    fun send(email: String, code: String, purpose: VerificationPurpose)
}

/**
 * 간편 로그인 제공자 쪽의 "앱 연결"도 끊는다 (탈퇴, 연결 끊기).
 * 카카오는 사용자와 앱의 연결을 따로 기억하므로 끊어야 사용자의 "연결된 서비스"에서 빠지고, 다시 가입할 때 동의를 새로 받는다.
 * 실패해도 우리 쪽 처리는 되돌리지 않는다 (구현이 로그만 남긴다). 끊을 것이 없는 제공자(구글 등)는 아무것도 하지 않는다
 */
fun interface SocialUnlinkPort {
    fun unlink(provider: AuthProvider, providerSubject: String)
}

/** 메일 서버 연결·인증 실패 등. 화면에는 원인 대신 "보내지 못했다"만 알린다 (원인은 서버 로그) */
class MailDeliveryFailed(cause: Throwable) : RuntimeException("인증 메일을 보내지 못했습니다", cause)
