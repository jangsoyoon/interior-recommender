package com.swacademy.interior.member.application.port.out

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

/** 메일 서버 연결·인증 실패 등. 화면에는 원인 대신 "보내지 못했다"만 알린다 (원인은 서버 로그) */
class MailDeliveryFailed(cause: Throwable) : RuntimeException("인증 메일을 보내지 못했습니다", cause)
