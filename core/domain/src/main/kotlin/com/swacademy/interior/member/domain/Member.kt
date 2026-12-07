package com.swacademy.interior.member.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/** 간편 로그인 제공자. 비밀번호는 우리 DB에 저장하지 않는다. DEV는 로컬 테스트 로그인 전용 (devlogin 프로필) */
enum class AuthProvider { KAKAO, GOOGLE, DEV }

enum class MemberStatus { ACTIVE, WITHDRAWN }

/**
 * 회원. 도메인 엔티티와 JPA 엔티티를 통합한다 (어노테이션은 메타데이터).
 * 상태는 도메인 메서드로만 바뀐다: join → rename … → withdraw
 *
 * 개인정보 원칙
 *  - 이메일·실명은 받지 않는다. 제공자의 회원 번호(subject)와 닉네임만 둔다
 *  - 행동 기록·재학습 데이터에는 회원 번호 대신 가명 키(interactionKey)만 쓴다
 *  - 탈퇴하면 닉네임과 제공자 번호를 지워서, 같은 카카오 계정으로 다시 가입하면 새 회원이 된다
 */
@Entity
@Table(name = "member")
class Member private constructor(
    @Id
    @Column(name = "member_id")
    val id: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false)
    val provider: AuthProvider,

    @Column(name = "joined_at", nullable = false)
    val joinedAt: Instant,

    providerSubject: String,
    nickname: String,
) {
    /** 제공자 쪽 회원 번호 (카카오 id, 구글 sub). 탈퇴하면 지운다 */
    @Column(name = "provider_subject", nullable = false)
    var providerSubject: String = providerSubject
        protected set

    @Column(name = "nickname", nullable = false)
    var nickname: String = nickname
        protected set

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: MemberStatus = MemberStatus.ACTIVE
        protected set

    @Column(name = "withdrawn_at")
    var withdrawnAt: Instant? = null
        protected set

    fun isActive(): Boolean = status == MemberStatus.ACTIVE

    /** 행동 기록에 남기는 가명 키. 회원 번호와 1:1이지만 이메일·닉네임은 담지 않는다 */
    fun interactionKey(): String = "m_$id"

    fun rename(newNickname: String) {
        check(isActive()) { "탈퇴한 회원은 닉네임을 바꿀 수 없습니다" }
        nickname = Nickname.validated(newNickname)
    }

    fun withdraw(at: Instant = Instant.now()) {
        check(isActive()) { "이미 탈퇴한 회원입니다" }
        status = MemberStatus.WITHDRAWN
        withdrawnAt = at
        nickname = WITHDRAWN_NICKNAME
        providerSubject = "withdrawn:$id"
    }

    override fun equals(other: Any?): Boolean = other is Member && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val WITHDRAWN_NICKNAME = "탈퇴한 회원"

        /**
         * 처음 로그인한 사람을 회원으로 만든다.
         * 제공자가 준 닉네임이 비었거나 규칙에 맞지 않으면 "회원" + 번호 앞자리로 시작한다 (나중에 바꿀 수 있음)
         */
        fun join(provider: AuthProvider, providerSubject: String, nicknameFromProvider: String?, at: Instant = Instant.now()): Member {
            require(providerSubject.isNotBlank()) { "제공자 회원 번호가 비어 있습니다" }
            val id = UUID.randomUUID().toString()
            val nickname = Nickname.orNull(nicknameFromProvider) ?: "회원${id.take(6)}"
            return Member(id, provider, at, providerSubject, nickname)
        }
    }
}

/** 닉네임 규칙: 앞뒤 공백 없이 2~20자 */
object Nickname {
    private const val MIN = 2
    private const val MAX = 20

    fun validated(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.length in MIN..MAX) { "닉네임은 ${MIN}~${MAX}자여야 합니다" }
        return trimmed
    }

    /** 제공자가 준 값처럼 믿을 수 없는 입력: 규칙에 맞으면 쓰고, 길면 자르고, 너무 짧으면 null */
    fun orNull(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty().take(MAX).trim()
        return trimmed.takeIf { it.length >= MIN }
    }
}

/**
 * 로그인 전 가명 ID(u_xxxx, 브라우저에 저장)와 회원의 연결.
 * 로그인 전에 남긴 행동 기록은 고치지 않고, 내보낼 때 이 연결로 같은 사람으로 묶는다.
 * 한 가명 ID는 한 회원에게만 연결된다 (공용 PC 등에서 다른 회원이 로그인해도 빼앗지 않음).
 */
@Entity
@Table(name = "anonymous_link")
class AnonymousLink private constructor(
    @Id
    @Column(name = "anonymous_id")
    val anonymousId: String,

    @Column(name = "member_id", nullable = false)
    val memberId: String,

    @Column(name = "linked_at", nullable = false)
    val linkedAt: Instant,
) {
    fun belongsTo(memberId: String): Boolean = this.memberId == memberId

    override fun equals(other: Any?): Boolean = other is AnonymousLink && other.anonymousId == anonymousId
    override fun hashCode(): Int = anonymousId.hashCode()

    companion object {
        private val FORMAT = Regex("^u_[0-9a-f-]{6,40}$")

        fun link(anonymousId: String, memberId: String, at: Instant = Instant.now()): AnonymousLink {
            require(FORMAT.matches(anonymousId)) { "가명 ID 형식이 아닙니다" }
            return AnonymousLink(anonymousId, memberId, at)
        }
    }
}

/**
 * 팔로우. 그 회원이 공개한 보드를 "팔로우" 피드에서 모아 본다.
 * 같은 쌍은 한 번만 (DB 유일 제약이 동시에 두 번 누른 경우를 막는다). 자기 자신은 팔로우할 수 없다
 */
@Entity
@Table(name = "member_follow")
class Follow private constructor(
    @Id
    @Column(name = "follow_id")
    val id: String,

    @Column(name = "follower_id", nullable = false)
    val followerId: String,

    @Column(name = "followee_id", nullable = false)
    val followeeId: String,

    @Column(name = "followed_at", nullable = false)
    val followedAt: Instant,
) {
    override fun equals(other: Any?): Boolean = other is Follow && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        fun of(followerId: String, followeeId: String, at: Instant = Instant.now()): Follow {
            require(followerId.isNotBlank() && followeeId.isNotBlank()) { "회원 번호가 비어 있습니다" }
            if (followerId == followeeId) throw MemberException.CannotFollowSelf(followerId)
            return Follow(UUID.randomUUID().toString(), followerId, followeeId, at)
        }
    }
}

sealed class MemberException(message: String) : RuntimeException(message) {
    class NotFound(val memberId: String) : MemberException("회원을 찾을 수 없습니다")
    class Withdrawn(val memberId: String) : MemberException("탈퇴한 회원입니다")
    class CannotFollowSelf(val memberId: String) : MemberException("자기 자신은 팔로우할 수 없습니다")
}
