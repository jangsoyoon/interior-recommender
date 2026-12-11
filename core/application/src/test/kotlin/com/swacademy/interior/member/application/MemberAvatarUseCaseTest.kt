package com.swacademy.interior.member.application

import com.swacademy.interior.member.application.fake.FakeMemberRepository
import com.swacademy.interior.member.application.port.`in`.MemberAvatarUseCase
import com.swacademy.interior.member.application.port.out.AvatarStoragePort
import com.swacademy.interior.member.application.port.out.StoredAvatar
import com.swacademy.interior.member.application.service.MemberAvatarService
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 프로필 사진. UseCase 인터페이스 기준으로만 테스트한다. */
class MemberAvatarUseCaseTest {

    private val members = FakeMemberRepository()
    private val storage = FakeAvatarStorage()
    private val avatars: MemberAvatarUseCase = MemberAvatarService(members, storage)

    private fun member(): Member = members.save(Member.join(AuthProvider.DEV, "다정한침대"))

    @Test
    fun `처음 가입하면 프로필 사진이 없다 (화면이 기본 아이콘을 그린다)`() {
        val me = member()

        assertThat(me.hasAvatar()).isFalse()
        assertThat(avatars.avatarOf(me.id)).isNull()
    }

    @Test
    fun `사진을 바꾸면 새 사진을 보여 주고 예전 사진은 지운다`() {
        val me = member()
        avatars.change(me.id, byteArrayOf(1))
        val first = me.avatarPath!!

        avatars.change(me.id, byteArrayOf(2))

        assertThat(me.avatarPath).isNotEqualTo(first)
        assertThat(storage.files).doesNotContainKey(first)
        assertThat(avatars.avatarOf(me.id)!!.bytes).containsExactly(2)
    }

    @Test
    fun `기본 아이콘으로 되돌리면 사진을 지운다`() {
        val me = member()
        avatars.change(me.id, byteArrayOf(1))

        avatars.reset(me.id)

        assertThat(me.hasAvatar()).isFalse()
        assertThat(storage.files).isEmpty()
    }

    @Test
    fun `탈퇴한 회원은 사진을 바꿀 수 없고, 사진도 보여 주지 않는다`() {
        val me = member()
        avatars.change(me.id, byteArrayOf(1))
        me.withdraw()

        assertThatThrownBy { avatars.change(me.id, byteArrayOf(2)) }.isInstanceOf(MemberException.Withdrawn::class.java)
        assertThat(avatars.avatarOf(me.id)).isNull()
    }

    private class FakeAvatarStorage : AvatarStoragePort {
        val files = mutableMapOf<String, ByteArray>()
        private var seq = 0
        override fun store(memberId: String, bytes: ByteArray): String = "avatars/$memberId-${++seq}.jpg".also { files[it] = bytes }
        override fun read(path: String): StoredAvatar? = files[path]?.let { StoredAvatar(it, "image/jpeg") }
        override fun delete(path: String) {
            files.remove(path)
        }
    }
}
