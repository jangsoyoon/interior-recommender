package com.swacademy.interior.member.application.service

import com.swacademy.interior.member.application.port.`in`.AddEmailCommand
import com.swacademy.interior.member.application.port.`in`.DemoMemberCommand
import com.swacademy.interior.member.application.port.`in`.DemoMemberUseCase
import com.swacademy.interior.member.application.port.`in`.EmailAccountUseCase
import com.swacademy.interior.member.application.port.`in`.EmailSignUpCommand
import com.swacademy.interior.member.application.port.`in`.EmailVerificationUseCase
import com.swacademy.interior.member.application.port.`in`.LoginMethodUseCase
import com.swacademy.interior.member.application.port.`in`.LoginMethods
import com.swacademy.interior.member.application.port.`in`.PasswordResetCommand
import com.swacademy.interior.member.application.port.out.EmailVerificationRepository
import com.swacademy.interior.member.application.port.out.MemberIdentityRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.application.port.out.PasswordCredentialRepository
import com.swacademy.interior.member.application.port.out.SecretHasherPort
import com.swacademy.interior.member.application.port.out.SocialUnlinkPort
import com.swacademy.interior.member.application.port.out.VerificationMailPort
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.Email
import com.swacademy.interior.member.domain.EmailVerification
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberException
import com.swacademy.interior.member.domain.MemberIdentity
import com.swacademy.interior.member.domain.Nickname
import com.swacademy.interior.member.domain.PasswordCredential
import com.swacademy.interior.member.domain.PasswordPolicy
import com.swacademy.interior.member.domain.VerificationPurpose
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant

/**
 * 이메일 가입·로그인·비밀번호 재설정, 로그인 방법 연결.
 *
 * 실패 기록(코드 오답 횟수, 비밀번호 실패 횟수·잠금)은 예외를 던져도 저장돼야 한다.
 * 그래서 VerificationFailed·InvalidCredentials·AccountLocked 는 롤백하지 않는다 (롤백하면 무제한으로 맞혀 볼 수 있다).
 */
@Service
@Transactional(
    noRollbackFor = [
        MemberException.VerificationFailed::class,
        MemberException.InvalidCredentials::class,
        MemberException.AccountLocked::class,
    ],
)
class EmailAccountService(
    private val members: MemberRepository,
    private val identities: MemberIdentityRepository,
    private val credentials: PasswordCredentialRepository,
    private val verifications: EmailVerificationRepository,
    private val hasher: SecretHasherPort,
    private val mail: VerificationMailPort,
    private val socialUnlink: SocialUnlinkPort,
) : EmailVerificationUseCase, EmailAccountUseCase, LoginMethodUseCase, DemoMemberUseCase {

    private val random = SecureRandom()
    private val nicknames = UniqueNickname(members)

    // ── 인증 코드 ──

    override fun requestCode(email: String, purpose: VerificationPurpose) {
        val address = Email.normalized(email)
        val registered = credentials.findByEmail(address) != null
        when (purpose) {
            VerificationPurpose.SIGN_UP -> if (registered) throw MemberException.EmailAlreadyUsed()
            VerificationPurpose.PASSWORD_RESET -> if (!registered) return
        }
        val now = Instant.now()
        if (verifications.countByEmailAndPurposeAndCreatedAtAfter(address, purpose, now.minus(RESEND_INTERVAL)) > 0 ||
            verifications.countByEmailAndPurposeAndCreatedAtAfter(address, purpose, now.minus(Duration.ofHours(1))) >= MAX_PER_HOUR
        ) {
            throw MemberException.VerificationTooFrequent()
        }
        val code = "%06d".format(random.nextInt(1_000_000))
        verifications.save(EmailVerification.issue(address, purpose, hasher.hash(code), now))
        mail.send(address, code, purpose)
    }

    override fun verifyCode(email: String, purpose: VerificationPurpose, code: String): String {
        val address = runCatching { Email.normalized(email) }.getOrElse { throw MemberException.VerificationFailed() }
        val verification = verifications.findFirstByEmailAndPurposeOrderByCreatedAtDesc(address, purpose)
            ?: throw MemberException.VerificationFailed()
        val trimmed = code.trim()
        val matches = trimmed.length == CODE_LENGTH && hasher.matches(trimmed, verification.codeHash)
        if (!verification.attempt(matches)) throw MemberException.VerificationFailed()
        return verification.id
    }

    // ── 이메일 계정 ──

    override fun signUp(command: EmailSignUpCommand): Member {
        val email = Email.normalized(command.email)
        val verification = readyVerification(command.verificationId, email, VerificationPurpose.SIGN_UP)
        PasswordPolicy.validate(command.password)
        if (credentials.findByEmail(email) != null) throw MemberException.EmailAlreadyUsed()
        val nickname = Nickname.validated(command.nickname)
        if (!nicknames.isFree(nickname)) throw MemberException.NicknameTaken()

        val member = members.save(Member.joinWithEmail(nickname))
        credentials.save(PasswordCredential.register(member.id, email, hasher.hash(command.password)))
        verification.consume()
        return member
    }

    /** 가입(signUp)과 같은 규칙(이메일 형식·비밀번호 규칙·닉네임 규칙)을 지킨다. 닉네임이 겹치면 숫자를 붙인다 */
    override fun register(command: DemoMemberCommand): Member {
        val email = Email.normalized(command.email)
        credentials.findByEmail(email)?.let { return activeMember(it.memberId) }
        PasswordPolicy.validate(command.password)
        val nickname = nicknames.freeOrSuffixed(Nickname.validated(command.nickname)) ?: throw MemberException.NicknameTaken()

        val member = members.save(Member.joinWithEmail(nickname))
        credentials.save(PasswordCredential.register(member.id, email, hasher.hash(command.password)))
        return member
    }

    override fun signIn(email: String, password: String): Member {
        val address = runCatching { Email.normalized(email) }.getOrElse { throw MemberException.InvalidCredentials() }
        val credential = credentials.findByEmail(address) ?: throw MemberException.InvalidCredentials()
        val now = Instant.now()
        credential.lockedUntil?.takeIf { credential.isLocked(now) }?.let { throw MemberException.AccountLocked(it) }

        if (!hasher.matches(password, credential.passwordHash)) {
            credential.recordFailure(now)
            credential.lockedUntil?.takeIf { credential.isLocked(now) }?.let { throw MemberException.AccountLocked(it) }
            throw MemberException.InvalidCredentials()
        }
        credential.recordSuccess()
        return activeMember(credential.memberId)
    }

    override fun resetPassword(command: PasswordResetCommand) {
        val email = Email.normalized(command.email)
        val verification = readyVerification(command.verificationId, email, VerificationPurpose.PASSWORD_RESET)
        PasswordPolicy.validate(command.newPassword)
        val credential = credentials.findByEmail(email) ?: throw MemberException.VerificationFailed()
        credential.changePassword(hasher.hash(command.newPassword))
        verification.consume()
    }

    // ── 로그인 방법 연결 ──

    @Transactional(readOnly = true)
    override fun loginMethods(memberId: String): LoginMethods {
        activeMember(memberId)
        return LoginMethods(
            email = credentials.findById(memberId)?.email,
            socialProviders = identities.findByMemberId(memberId).map { it.provider }.sorted(),
        )
    }

    override fun linkSocial(memberId: String, provider: AuthProvider, providerSubject: String, takeOver: Boolean) {
        activeMember(memberId)
        val existing = identities.findByProviderAndProviderSubject(provider, providerSubject)
        if (existing?.memberId == memberId) return // 이미 내 것
        if (identities.findByMemberId(memberId).any { it.provider == provider }) throw MemberException.AlreadyLinked(provider)

        if (existing == null) {
            identities.save(MemberIdentity.link(memberId, provider, providerSubject))
            return
        }
        val other = members.findById(existing.memberId)
        val otherRemaining = loginMethodCount(existing.memberId) - 1
        if (!takeOver) throw MemberException.IdentityInUse(provider, other?.nickname.orEmpty(), otherRemaining > 0)
        existing.transferTo(memberId)
        // 들어갈 방법이 없어진 계정은 탈퇴 처리 (닉네임을 비우고, 남은 로그인 정보도 없다)
        if (otherRemaining == 0 && other != null && other.isActive()) other.withdraw()
    }

    private fun loginMethodCount(memberId: String): Int =
        identities.findByMemberId(memberId).size + if (credentials.findById(memberId) != null) 1 else 0

    override fun unlinkSocial(memberId: String, provider: AuthProvider) {
        activeMember(memberId)
        val target = identities.findByMemberId(memberId).firstOrNull { it.provider == provider }
            ?: throw MemberException.NotLinked(provider)
        if (loginMethodCount(memberId) - 1 < 1) throw MemberException.LastLoginMethod()
        identities.delete(target)
        socialUnlink.unlink(target.provider, target.providerSubject)
    }

    override fun addEmail(memberId: String, command: AddEmailCommand) {
        activeMember(memberId)
        if (credentials.findById(memberId) != null) throw MemberException.AlreadyLinked(AuthProvider.EMAIL)
        val email = Email.normalized(command.email)
        val verification = readyVerification(command.verificationId, email, VerificationPurpose.SIGN_UP)
        PasswordPolicy.validate(command.password)
        if (credentials.findByEmail(email) != null) throw MemberException.EmailAlreadyUsed()
        credentials.save(PasswordCredential.register(memberId, email, hasher.hash(command.password)))
        verification.consume()
    }

    private fun readyVerification(id: String, email: String, purpose: VerificationPurpose): EmailVerification {
        val verification = verifications.findById(id) ?: throw MemberException.VerificationFailed()
        if (!verification.isReadyToUse(email, purpose)) throw MemberException.VerificationFailed()
        return verification
    }

    private fun activeMember(memberId: String): Member {
        val member = members.findById(memberId) ?: throw MemberException.NotFound(memberId)
        if (!member.isActive()) throw MemberException.Withdrawn(memberId)
        return member
    }

    companion object {
        const val CODE_LENGTH = 6
        const val MAX_PER_HOUR = 5
        val RESEND_INTERVAL: Duration = Duration.ofMinutes(1)
    }
}
