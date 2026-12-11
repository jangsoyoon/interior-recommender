package com.swacademy.interior.member.application.service

import com.swacademy.interior.member.application.port.`in`.MemberAvatarUseCase
import com.swacademy.interior.member.application.port.out.AvatarStoragePort
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.application.port.out.StoredAvatar
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class MemberAvatarService(
    private val members: MemberRepository,
    private val storage: AvatarStoragePort,
) : MemberAvatarUseCase {

    override fun change(memberId: String, photo: ByteArray): Member {
        require(photo.size <= MAX_BYTES) { "프로필 사진은 10MB까지 올릴 수 있어요" }
        val member = activeMember(memberId)
        val path = storage.store(memberId, photo)
        member.changeAvatar(path)?.let(storage::delete)
        return members.save(member)
    }

    override fun reset(memberId: String): Member {
        val member = activeMember(memberId)
        member.resetAvatar()?.let(storage::delete)
        return members.save(member)
    }

    @Transactional(readOnly = true)
    override fun avatarOf(memberId: String): StoredAvatar? {
        val member = members.findById(memberId)?.takeIf(Member::isActive) ?: return null
        return member.avatarPath?.let(storage::read)
    }

    private fun activeMember(memberId: String): Member {
        val member = members.findById(memberId) ?: throw MemberException.NotFound(memberId)
        if (!member.isActive()) throw MemberException.Withdrawn(memberId)
        return member
    }

    companion object {
        private const val MAX_BYTES = 10 * 1024 * 1024
    }
}
