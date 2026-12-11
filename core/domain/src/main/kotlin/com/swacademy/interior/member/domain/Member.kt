package com.swacademy.interior.member.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * 로그인 방법. KAKAO·GOOGLE·DEV 는 간편 로그인(MemberIdentity), EMAIL 은 이메일·비밀번호(PasswordCredential).
 * DEV는 로컬 테스트 로그인 전용 (devlogin 프로필)
 */
enum class AuthProvider {
    KAKAO, GOOGLE, DEV, EMAIL;

    fun isSocial(): Boolean = this != EMAIL
}

enum class MemberStatus { ACTIVE, WITHDRAWN }

/**
 * 회원. 도메인 엔티티와 JPA 엔티티를 통합한다 (어노테이션은 메타데이터).
 * 상태는 도메인 메서드로만 바뀐다: join → rename … → withdraw
 *
 * 로그인 방법은 회원과 따로 둔다 (LoginMethods.kt): 한 회원에 이메일 1개 + 간편 로그인 여러 개를 연결할 수 있다.
 *
 * 개인정보 원칙
 *  - 실명은 받지 않는다. 이메일은 이메일로 가입·연결한 경우에만 로그인 정보(PasswordCredential)에 둔다
 *  - 행동 기록·재학습 데이터에는 회원 번호 대신 가명 키(interactionKey)만 쓴다
 *  - 탈퇴하면 닉네임을 지우고 로그인 방법을 모두 끊어서(서비스가 삭제), 같은 계정으로 다시 가입하면 새 회원이 된다
 */
@Entity
@Table(name = "member")
class Member private constructor(
    @Id
    @Column(name = "member_id")
    val id: String,

    /** 처음 가입한 방법. 지금 쓸 수 있는 로그인 방법은 MemberIdentity·PasswordCredential 이 정한다 */
    @Enumerated(EnumType.STRING)
    @Column(name = "joined_via", nullable = false)
    val joinedVia: AuthProvider,

    @Column(name = "joined_at", nullable = false)
    val joinedAt: Instant,

    nickname: String,
) {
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

    /** 프로필 사진이 저장된 경로 (저장소가 정한 값). 없으면 화면이 기본 아이콘(버섯집)을 그린다 */
    @Column(name = "avatar_path", length = 500)
    var avatarPath: String? = null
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
        avatarPath = null
    }

    fun hasAvatar(): Boolean = avatarPath != null

    /** 프로필 사진을 바꾼다. @return 바꾸기 전 경로 (저장소에서 지우라고) */
    fun changeAvatar(path: String): String? {
        check(isActive()) { "탈퇴한 회원은 프로필 사진을 바꿀 수 없습니다" }
        require(path.isNotBlank()) { "프로필 사진 경로가 비어 있습니다" }
        val before = avatarPath
        avatarPath = path
        return before
    }

    /** 기본 아이콘으로 되돌린다. @return 지운 경로 (없었으면 null) */
    fun resetAvatar(): String? {
        val before = avatarPath
        avatarPath = null
        return before
    }

    override fun equals(other: Any?): Boolean = other is Member && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val WITHDRAWN_NICKNAME = "탈퇴한 회원"

        /**
         * 처음 로그인한 사람을 회원으로 만든다. 로그인 방법(MemberIdentity·PasswordCredential)은 서비스가 따로 붙인다.
         * 제공자가 준 닉네임이 비었거나 규칙에 맞지 않으면 "회원" + 번호 앞자리로 시작한다 (나중에 바꿀 수 있음)
         */
        fun join(joinedVia: AuthProvider, nicknameFromProvider: String?, at: Instant = Instant.now()): Member {
            val id = UUID.randomUUID().toString()
            val nickname = Nickname.orNull(nicknameFromProvider) ?: "회원${id.take(6)}"
            return Member(id, joinedVia, at, nickname)
        }

        /** 이메일 가입: 사용자가 직접 정한 닉네임 (규칙에 맞지 않으면 거절) */
        fun joinWithEmail(nickname: String, at: Instant = Instant.now()): Member =
            Member(UUID.randomUUID().toString(), AuthProvider.EMAIL, at, Nickname.validated(nickname))
    }
}

/**
 * 닉네임 규칙: 2~20자, 한글·영문·숫자와 _ - . 만, 공백 없이. 한글·영문·숫자가 한 글자는 있어야 한다 (기호만은 안 됨).
 * 같은 닉네임은 활동 중인 회원 사이에서 하나 (대소문자 구분 없이, 서비스와 DB 부분 유일 색인이 지킨다)
 */
object Nickname {
    const val MIN = 2
    const val MAX = 20
    private val ALLOWED = Regex("^[가-힣A-Za-z0-9_.-]+$")
    private val LETTER_OR_DIGIT = Regex("[가-힣A-Za-z0-9]")
    private val DISALLOWED_CHAR = Regex("[^가-힣A-Za-z0-9_.-]")

    fun validated(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.length in MIN..MAX) { "닉네임은 ${MIN}~${MAX}자여야 합니다" }
        require(ALLOWED.matches(trimmed)) { "닉네임에는 한글·영문·숫자와 _ - . 만 쓸 수 있습니다 (공백 불가)" }
        require(LETTER_OR_DIGIT.containsMatchIn(trimmed)) { "닉네임에 한글·영문·숫자가 들어가야 합니다" }
        return trimmed
    }

    fun isValid(raw: String): Boolean = runCatching { validated(raw) }.isSuccess

    /** 제공자가 준 값처럼 믿을 수 없는 입력: 쓸 수 없는 글자(공백·이모지 등)를 빼고, 길면 자르고, 규칙에 안 맞으면 null */
    fun orNull(raw: String?): String? {
        val cleaned = raw.orEmpty().replace(DISALLOWED_CHAR, "").take(MAX)
        return cleaned.takeIf(::isValid)
    }

    /** 이미 쓰는 닉네임일 때 붙일 번호: "나무결집" → "나무결집4821" (20자를 넘지 않게 앞을 자른다) */
    fun withSuffix(base: String, suffix: String): String = base.take(MAX - suffix.length) + suffix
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

    // ── 이메일 가입·로그인·계정 연결 ──
    class EmailAlreadyUsed : MemberException("이미 가입된 이메일입니다")
    class NicknameTaken : MemberException("이미 쓰고 있는 닉네임입니다")
    /** 이메일이 없거나 비밀번호가 틀림. 어느 쪽인지 알려 주지 않는다 (가입 여부 탐색 방지) */
    class InvalidCredentials : MemberException("이메일 또는 비밀번호가 맞지 않습니다")
    class AccountLocked(val until: Instant) : MemberException("로그인을 여러 번 실패해 잠시 막혔습니다. 잠시 후 다시 시도해 주세요")
    class VerificationFailed : MemberException("인증 코드가 맞지 않거나 만료되었습니다")
    class VerificationTooFrequent : MemberException("인증 메일을 너무 자주 요청했습니다. 잠시 후 다시 시도해 주세요")
    /**
     * 이 간편 로그인이 다른 회원에 연결돼 있다. 연결을 옮길 수 있다 (takeOver).
     * @param otherNickname 그 회원의 닉네임 (방금 그 로그인을 통과한 본인에게만 보여 준다)
     * @param otherKeepsAccount 옮겨도 그 회원에게 다른 로그인 방법이 남는지. false 면 옮길 때 그 회원은 탈퇴 처리된다
     */
    class IdentityInUse(val provider: AuthProvider, val otherNickname: String, val otherKeepsAccount: Boolean) :
        MemberException("이미 다른 계정에 연결된 로그인입니다")
    class AlreadyLinked(val provider: AuthProvider) : MemberException("이미 연결된 로그인 방법입니다")
    class LastLoginMethod : MemberException("로그인 방법이 하나는 남아 있어야 합니다")
    class NotLinked(val provider: AuthProvider) : MemberException("연결되지 않은 로그인 방법입니다")
}
