package com.swacademy.interior.member.application.service

import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.domain.MemberStatus
import com.swacademy.interior.member.domain.Nickname
import java.security.SecureRandom

/** 닉네임 중복 규칙. 회원 서비스와 이메일 가입 서비스가 같이 쓴다 (스프링 빈이 아닌 도우미) */
internal class UniqueNickname(private val members: MemberRepository) {
    private val random = SecureRandom()

    /** memberId 가 주어지면 그 회원 자신이 쓰는 닉네임은 비어 있는 것으로 본다 */
    fun isFree(nickname: String, memberId: String? = null): Boolean {
        val owner = members.findFirstByNicknameIgnoreCaseAndStatus(nickname, MemberStatus.ACTIVE)
        return owner == null || owner.id == memberId
    }

    /**
     * 간편 로그인 가입: 제공자 닉네임이 이미 있으면 뒤에 숫자 4자리를 붙인다. 계속 겹치면 null (→ 기본 닉네임)
     * 사용자가 직접 고르는 이메일 가입·닉네임 변경은 붙이지 않고 NicknameTaken 으로 알린다.
     */
    fun freeOrSuffixed(nickname: String?): String? {
        val base = nickname ?: return null
        if (isFree(base)) return base
        repeat(5) {
            val candidate = Nickname.withSuffix(base, "%04d".format(random.nextInt(10_000)))
            if (isFree(candidate)) return candidate
        }
        return null
    }
}
