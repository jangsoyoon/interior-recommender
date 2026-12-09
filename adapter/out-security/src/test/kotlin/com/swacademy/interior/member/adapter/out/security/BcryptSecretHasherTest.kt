package com.swacademy.interior.member.adapter.out.security

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class BcryptSecretHasherTest {
    private val hasher = BcryptSecretHasher()

    @Test
    fun `원문은 저장되지 않고, 같은 비밀번호만 맞는다`() {
        val hash = hasher.hash("roomate1")

        assertThat(hash).doesNotContain("roomate1").startsWith("$2")
        assertThat(hasher.hash("roomate1")).isNotEqualTo(hash) // 솔트
        assertThat(hasher.matches("roomate1", hash)).isTrue()
        assertThat(hasher.matches("roomate2", hash)).isFalse()
    }
}
