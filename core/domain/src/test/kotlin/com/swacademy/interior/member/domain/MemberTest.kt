package com.swacademy.interior.member.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class MemberTest {

    @Test
    fun `제공자 닉네임으로 가입하고 가명 키는 회원 번호에서 만든다`() {
        val member = Member.join(AuthProvider.KAKAO, "12345", "나무결집")

        assertThat(member.nickname).isEqualTo("나무결집")
        assertThat(member.isActive()).isTrue()
        assertThat(member.interactionKey()).isEqualTo("m_${member.id}")
    }

    @Test
    fun `제공자 닉네임이 비었거나 한 글자면 기본 닉네임으로 시작한다`() {
        assertThat(Member.join(AuthProvider.GOOGLE, "sub-1", null).nickname).startsWith("회원")
        assertThat(Member.join(AuthProvider.GOOGLE, "sub-2", " 김 ").nickname).startsWith("회원")
    }

    @Test
    fun `제공자 닉네임이 길면 20자로 자른다`() {
        assertThat(Member.join(AuthProvider.KAKAO, "1", "가".repeat(30)).nickname).hasSize(20)
    }

    @Test
    fun `닉네임은 2~20자로만 바꿀 수 있다`() {
        val member = Member.join(AuthProvider.KAKAO, "1", "처음이름")

        member.rename("  오트밀하우스 ")
        assertThat(member.nickname).isEqualTo("오트밀하우스")
        assertThatThrownBy { member.rename("a") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { member.rename("가".repeat(21)) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `탈퇴하면 닉네임과 제공자 번호를 지운다`() {
        val member = Member.join(AuthProvider.KAKAO, "12345", "나무결집")

        member.withdraw()

        assertThat(member.isActive()).isFalse()
        assertThat(member.nickname).isEqualTo(Member.WITHDRAWN_NICKNAME)
        assertThat(member.providerSubject).doesNotContain("12345")
        assertThat(member.withdrawnAt).isNotNull()
    }

    @Test
    fun `탈퇴한 회원은 다시 탈퇴하거나 닉네임을 바꿀 수 없다`() {
        val member = Member.join(AuthProvider.KAKAO, "1", "나무결집").apply { withdraw() }

        assertThatThrownBy { member.withdraw() }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy { member.rename("새이름") }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `가명 ID는 화면이 만드는 형식만 연결한다`() {
        assertThat(AnonymousLink.link("u_3f2a9c1b-4d5e", "m-1").belongsTo("m-1")).isTrue()
        assertThatThrownBy { AnonymousLink.link("someone@example.com", "m-1") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
