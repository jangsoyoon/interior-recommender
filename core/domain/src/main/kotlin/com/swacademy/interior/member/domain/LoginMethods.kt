package com.swacademy.interior.member.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * 로그인 방법. 한 회원에 이메일·비밀번호 하나(PasswordCredential)와 간편 로그인 여러 개(MemberIdentity)를 붙일 수 있다.
 * 비밀번호·인증 코드는 해시만 받는다. 해시를 만들고 비교하는 일은 서비스가 포트(SecretHasherPort)로 한다.
 */

/** 이메일: 앞뒤 공백을 지우고 소문자로 맞춘다 (같은 주소를 대소문자로 두 번 가입하지 못하게) */
object Email {
    private val FORMAT = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private const val MAX = 254

    fun normalized(raw: String): String {
        val email = raw.trim().lowercase()
        require(email.length <= MAX && FORMAT.matches(email)) { "이메일 형식이 아닙니다" }
        return email
    }
}

/** 비밀번호 규칙: 8~20자, 영문과 숫자를 모두 포함 (특수문자는 넣어도 되고 안 넣어도 된다) */
object PasswordPolicy {
    const val MIN = 8
    const val MAX = 20

    fun validate(raw: String) {
        require(raw.length in MIN..MAX) { "비밀번호는 ${MIN}~${MAX}자여야 합니다" }
        require(raw.any { it.isLetter() } && raw.any { it.isDigit() }) { "비밀번호에는 영문과 숫자가 모두 들어가야 합니다" }
    }
}

/** 간편 로그인 연결: (제공자, 제공자 회원 번호) → 회원. 같은 카카오 계정은 한 회원에게만 (DB 유일 제약) */
@Entity
@Table(name = "member_identity")
class MemberIdentity private constructor(
    @Id
    @Column(name = "identity_id")
    val id: String,

    memberId: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false)
    val provider: AuthProvider,

    /** 카카오 id, 구글 sub */
    @Column(name = "provider_subject", nullable = false)
    val providerSubject: String,

    linkedAt: Instant,
) {
    @Column(name = "member_id", nullable = false)
    var memberId: String = memberId
        protected set

    @Column(name = "linked_at", nullable = false)
    var linkedAt: Instant = linkedAt
        protected set

    /**
     * 이 간편 로그인을 다른 회원으로 옮긴다 (계정 연결의 "이 계정으로 옮기기").
     * 지우고 새로 만들지 않고 주인만 바꾼다: 같은 (제공자, 번호)를 지우고 넣으면 DB 반영 순서(INSERT → DELETE) 때문에 유일 제약에 걸린다
     */
    fun transferTo(newMemberId: String, at: Instant = Instant.now()) {
        require(newMemberId.isNotBlank()) { "회원 번호가 비어 있습니다" }
        memberId = newMemberId
        linkedAt = at
    }

    override fun equals(other: Any?): Boolean = other is MemberIdentity && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        fun link(memberId: String, provider: AuthProvider, providerSubject: String, at: Instant = Instant.now()): MemberIdentity {
            require(provider.isSocial()) { "간편 로그인 제공자가 아닙니다: $provider" }
            require(providerSubject.isNotBlank()) { "제공자 회원 번호가 비어 있습니다" }
            return MemberIdentity(UUID.randomUUID().toString(), memberId, provider, providerSubject, at)
        }
    }
}

/**
 * 이메일·비밀번호 로그인 정보. 회원당 하나 (member_id 가 키), 이메일은 전체에서 하나.
 * 연속으로 5번 틀리면 15분 동안 막는다 (무차별 대입 방지). 맞히면 실패 횟수를 지운다.
 */
@Entity
@Table(name = "member_credential")
class PasswordCredential private constructor(
    @Id
    @Column(name = "member_id")
    val memberId: String,

    @Column(name = "email", nullable = false)
    val email: String,

    passwordHash: String,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,
) {
    @Column(name = "password_hash", nullable = false)
    var passwordHash: String = passwordHash
        protected set

    @Column(name = "password_changed_at", nullable = false)
    var passwordChangedAt: Instant = createdAt
        protected set

    @Column(name = "failed_attempts", nullable = false)
    var failedAttempts: Int = 0
        protected set

    @Column(name = "locked_until")
    var lockedUntil: Instant? = null
        protected set

    fun isLocked(now: Instant = Instant.now()): Boolean = lockedUntil?.isAfter(now) == true

    /** 비밀번호가 틀렸을 때. 5번째 실패에서 잠근다 */
    fun recordFailure(now: Instant = Instant.now()) {
        failedAttempts += 1
        if (failedAttempts >= MAX_FAILURES) {
            lockedUntil = now.plus(LOCK_DURATION)
            failedAttempts = 0
        }
    }

    fun recordSuccess() {
        failedAttempts = 0
        lockedUntil = null
    }

    /** 비밀번호 재설정·변경. 잠금도 푼다 (메일 인증을 거쳤으므로) */
    fun changePassword(newHash: String, now: Instant = Instant.now()) {
        require(newHash.isNotBlank()) { "비밀번호 해시가 비어 있습니다" }
        passwordHash = newHash
        passwordChangedAt = now
        recordSuccess()
    }

    override fun equals(other: Any?): Boolean = other is PasswordCredential && other.memberId == memberId
    override fun hashCode(): Int = memberId.hashCode()

    companion object {
        const val MAX_FAILURES = 5
        val LOCK_DURATION: Duration = Duration.ofMinutes(15)

        fun register(memberId: String, email: String, passwordHash: String, at: Instant = Instant.now()): PasswordCredential {
            require(passwordHash.isNotBlank()) { "비밀번호 해시가 비어 있습니다" }
            return PasswordCredential(memberId, Email.normalized(email), passwordHash, at)
        }
    }
}

enum class VerificationPurpose {
    /** 이메일 가입, 또는 간편 로그인 회원이 이메일 로그인을 추가할 때 */
    SIGN_UP,
    PASSWORD_RESET,
}

/**
 * 이메일 인증 코드 (6자리). 코드는 해시로만 둔다.
 *  - 10분 안에 맞혀야 하고, 5번 틀리면 이 코드는 못 쓴다 (새로 받아야 함)
 *  - 맞힌 뒤 30분 안에 가입·재설정을 마쳐야 하고, 한 번 쓰면 끝
 */
@Entity
@Table(name = "email_verification")
class EmailVerification private constructor(
    @Id
    @Column(name = "verification_id")
    val id: String,

    @Column(name = "email", nullable = false)
    val email: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false)
    val purpose: VerificationPurpose,

    @Column(name = "code_hash", nullable = false)
    val codeHash: String,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,

    @Column(name = "expires_at", nullable = false)
    val expiresAt: Instant,
) {
    @Column(name = "attempts", nullable = false)
    var attempts: Int = 0
        protected set

    @Column(name = "verified_at")
    var verifiedAt: Instant? = null
        protected set

    @Column(name = "consumed_at")
    var consumedAt: Instant? = null
        protected set

    /** 코드를 맞혀 볼 수 있는지 (만료·시도 초과·이미 사용 아님) */
    fun canAttempt(now: Instant = Instant.now()): Boolean =
        consumedAt == null && verifiedAt == null && now.isBefore(expiresAt) && attempts < MAX_ATTEMPTS

    /**
     * 코드 확인 결과를 남긴다. 맞는지는 서비스가 해시로 비교해서 넘긴다.
     * @return 이번에 인증됐으면 true
     */
    fun attempt(codeMatches: Boolean, now: Instant = Instant.now()): Boolean {
        if (!canAttempt(now)) return false
        attempts += 1
        if (!codeMatches) return false
        verifiedAt = now
        return true
    }

    /** 인증을 마쳤고 아직 쓰지 않았으며 30분이 지나지 않았는지 */
    fun isReadyToUse(email: String, purpose: VerificationPurpose, now: Instant = Instant.now()): Boolean {
        val verified = verifiedAt ?: return false
        return consumedAt == null && this.email == email && this.purpose == purpose && now.isBefore(verified.plus(USE_WINDOW))
    }

    fun consume(now: Instant = Instant.now()) {
        check(consumedAt == null) { "이미 사용한 인증입니다" }
        consumedAt = now
    }

    override fun equals(other: Any?): Boolean = other is EmailVerification && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val MAX_ATTEMPTS = 5
        val CODE_TTL: Duration = Duration.ofMinutes(10)
        val USE_WINDOW: Duration = Duration.ofMinutes(30)

        fun issue(email: String, purpose: VerificationPurpose, codeHash: String, at: Instant = Instant.now()): EmailVerification =
            EmailVerification(UUID.randomUUID().toString(), Email.normalized(email), purpose, codeHash, at, at.plus(CODE_TTL))
    }
}
