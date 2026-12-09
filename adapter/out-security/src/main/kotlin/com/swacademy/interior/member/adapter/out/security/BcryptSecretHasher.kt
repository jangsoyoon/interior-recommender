package com.swacademy.interior.member.adapter.out.security

import com.swacademy.interior.member.application.port.out.SecretHasherPort
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.stereotype.Component

/** BCrypt (cost 10). 같은 비밀번호도 매번 다른 해시가 나오고(솔트), 원문으로 되돌릴 수 없다 */
@Component
class BcryptSecretHasher : SecretHasherPort {
    private val encoder = BCryptPasswordEncoder(10)

    override fun hash(raw: String): String = encoder.encode(raw)!!

    override fun matches(raw: String, hash: String): Boolean = encoder.matches(raw, hash)
}
