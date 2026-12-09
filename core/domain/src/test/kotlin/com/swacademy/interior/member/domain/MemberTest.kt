package com.swacademy.interior.member.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class MemberTest {

    @Test
    fun `제공자 닉네임으로 가입하고 가명 키는 회원 번호에서 만든다`() {
        val member = Member.join(AuthProvider.KAKAO, "나무결집")

        assertThat(member.nickname).isEqualTo("나무결집")
        assertThat(member.isActive()).isTrue()
        assertThat(member.interactionKey()).isEqualTo("m_${member.id}")
    }

    @Test
    fun `제공자 닉네임이 비었거나 한 글자면 기본 닉네임으로 시작한다`() {
        assertThat(Member.join(AuthProvider.GOOGLE, null).nickname).startsWith("회원")
        assertThat(Member.join(AuthProvider.GOOGLE, " 김 ").nickname).startsWith("회원")
    }

    @Test
    fun `제공자 닉네임이 길면 20자로 자른다`() {
        assertThat(Member.join(AuthProvider.KAKAO, "가".repeat(30)).nickname).hasSize(20)
    }

    @Test
    fun `닉네임은 2~20자로만 바꿀 수 있다`() {
        val member = Member.join(AuthProvider.KAKAO, "처음이름")

        member.rename("  오트밀하우스 ")
        assertThat(member.nickname).isEqualTo("오트밀하우스")
        assertThatThrownBy { member.rename("a") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { member.rename("가".repeat(21)) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `탈퇴하면 닉네임을 지운다 (로그인 방법은 서비스가 지운다)`() {
        val member = Member.join(AuthProvider.KAKAO, "나무결집")

        member.withdraw()

        assertThat(member.isActive()).isFalse()
        assertThat(member.nickname).isEqualTo(Member.WITHDRAWN_NICKNAME)
        assertThat(member.withdrawnAt).isNotNull()
    }

    @Test
    fun `탈퇴한 회원은 다시 탈퇴하거나 닉네임을 바꿀 수 없다`() {
        val member = Member.join(AuthProvider.KAKAO, "나무결집").apply { withdraw() }

        assertThatThrownBy { member.withdraw() }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy { member.rename("새이름") }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `닉네임은 공백이나 기호만으로 만들 수 없고, 한글·영문·숫자와 밑줄·하이픈·마침표만 쓴다`() {
        val member = Member.join(AuthProvider.KAKAO, "처음이름")

        listOf("   ", "!!@@", "__..", "나무 결집", "나무결집🌿").forEach { bad ->
            assertThatThrownBy { member.rename(bad) }.isInstanceOf(IllegalArgumentException::class.java)
        }
        member.rename("wood_house.01")
        assertThat(member.nickname).isEqualTo("wood_house.01")
    }

    @Test
    fun `제공자 닉네임의 공백·이모지는 빼고 쓰고, 기호만 남으면 기본 닉네임`() {
        assertThat(Member.join(AuthProvider.KAKAO, "나무 결집 🌿").nickname).isEqualTo("나무결집")
        assertThat(Member.join(AuthProvider.KAKAO, "★☆★").nickname).startsWith("회원")
        assertThat(Member.join(AuthProvider.KAKAO, "__").nickname).startsWith("회원")
    }

    @Test
    fun `이미 쓰는 닉네임 뒤에 번호를 붙여도 20자를 넘지 않는다`() {
        assertThat(Nickname.withSuffix("가".repeat(20), "1234")).hasSize(20).endsWith("1234")
    }

    @Test
    fun `이메일 가입은 사용자가 정한 닉네임이 규칙에 맞아야 한다`() {
        assertThat(Member.joinWithEmail(" 오트밀하우스 ").nickname).isEqualTo("오트밀하우스")
        assertThat(Member.joinWithEmail("오트밀하우스").joinedVia).isEqualTo(AuthProvider.EMAIL)
        assertThatThrownBy { Member.joinWithEmail("a") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `가명 ID는 화면이 만드는 형식만 연결한다`() {
        assertThat(AnonymousLink.link("u_3f2a9c1b-4d5e", "m-1").belongsTo("m-1")).isTrue()
        assertThatThrownBy { AnonymousLink.link("someone@example.com", "m-1") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
