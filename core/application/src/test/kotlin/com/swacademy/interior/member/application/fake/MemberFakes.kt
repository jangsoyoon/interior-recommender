package com.swacademy.interior.member.application.fake

import com.swacademy.interior.member.application.port.out.AvatarStoragePort
import com.swacademy.interior.member.application.port.out.StoredAvatar
import com.swacademy.interior.member.application.port.out.AnonymousLinkRepository
import com.swacademy.interior.member.application.port.out.EmailVerificationRepository
import com.swacademy.interior.member.application.port.out.MemberIdentityRepository
import com.swacademy.interior.member.application.port.out.MemberRepository
import com.swacademy.interior.member.application.port.out.PasswordCredentialRepository
import com.swacademy.interior.member.application.port.out.SecretHasherPort
import com.swacademy.interior.member.application.port.out.VerificationMailPort
import com.swacademy.interior.member.domain.AnonymousLink
import com.swacademy.interior.member.domain.AuthProvider
import com.swacademy.interior.member.domain.EmailVerification
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.MemberIdentity
import com.swacademy.interior.member.domain.MemberStatus
import com.swacademy.interior.member.domain.PasswordCredential
import com.swacademy.interior.member.domain.VerificationPurpose
import java.time.Instant

class FakeMemberRepository : MemberRepository {
    val saved = linkedMapOf<String, Member>()
    override fun save(member: Member): Member = member.also { saved[it.id] = it }
    override fun findById(id: String): Member? = saved[id]
    override fun findAllByIdIn(ids: Collection<String>): List<Member> = saved.values.filter { it.id in ids }
    override fun findFirstByNicknameIgnoreCaseAndStatus(nickname: String, status: MemberStatus): Member? =
        saved.values.firstOrNull { it.nickname.equals(nickname, ignoreCase = true) && it.status == status }
}

class FakeAnonymousLinkRepository : AnonymousLinkRepository {
    val saved = linkedMapOf<String, AnonymousLink>()
    override fun save(link: AnonymousLink): AnonymousLink = link.also { saved[it.anonymousId] = it }
    override fun findById(anonymousId: String): AnonymousLink? = saved[anonymousId]
}

/** DB 유일 제약 (provider, provider_subject)·(member_id, provider)도 흉내 낸다 */
class FakeIdentityRepository : MemberIdentityRepository {
    val saved = linkedMapOf<String, MemberIdentity>()
    override fun save(identity: MemberIdentity): MemberIdentity {
        check(saved.values.none { it.id != identity.id && it.provider == identity.provider && it.providerSubject == identity.providerSubject })
        check(saved.values.none { it.id != identity.id && it.memberId == identity.memberId && it.provider == identity.provider })
        return identity.also { saved[it.id] = it }
    }
    override fun delete(identity: MemberIdentity) {
        saved.remove(identity.id)
    }
    override fun findByProviderAndProviderSubject(provider: AuthProvider, providerSubject: String): MemberIdentity? =
        saved.values.firstOrNull { it.provider == provider && it.providerSubject == providerSubject }
    override fun findByMemberId(memberId: String): List<MemberIdentity> = saved.values.filter { it.memberId == memberId }
}

class FakeCredentialRepository : PasswordCredentialRepository {
    val saved = linkedMapOf<String, PasswordCredential>()
    override fun save(credential: PasswordCredential): PasswordCredential = credential.also { saved[it.memberId] = it }
    override fun delete(credential: PasswordCredential) {
        saved.remove(credential.memberId)
    }
    override fun findById(memberId: String): PasswordCredential? = saved[memberId]
    override fun findByEmail(email: String): PasswordCredential? = saved.values.firstOrNull { it.email == email }
}

class FakeVerificationRepository : EmailVerificationRepository {
    val saved = mutableListOf<EmailVerification>()
    override fun save(verification: EmailVerification): EmailVerification = verification.also {
        saved.removeIf { v -> v.id == it.id }
        saved += it
    }
    override fun findById(id: String): EmailVerification? = saved.firstOrNull { it.id == id }
    override fun findFirstByEmailAndPurposeOrderByCreatedAtDesc(email: String, purpose: VerificationPurpose): EmailVerification? =
        saved.filter { it.email == email && it.purpose == purpose }.maxByOrNull { it.createdAt }
    override fun countByEmailAndPurposeAndCreatedAtAfter(email: String, purpose: VerificationPurpose, since: Instant): Long =
        saved.count { it.email == email && it.purpose == purpose && it.createdAt.isAfter(since) }.toLong()

    /** 재발송 제한을 건너뛰려고 보낸 시각을 과거로 */
    fun ageAll() {
        val old = saved.toList()
        saved.clear()
        old.forEach { saved += it.copyIssuedAt(it.createdAt.minusSeconds(3600 * 2)) }
    }
}

/** 테스트용: 보낸 시각만 바꾼 같은 코드 (도메인 팩토리로 다시 만든다) */
private fun EmailVerification.copyIssuedAt(at: Instant): EmailVerification =
    EmailVerification.issue(email, purpose, codeHash, at)

/** 해시를 흉내 낸다: 앞에 표시만 붙인다 */
class FakeHasher : SecretHasherPort {
    override fun hash(raw: String): String = "hashed:$raw"
    override fun matches(raw: String, hash: String): Boolean = hash == "hashed:$raw"
}

/** 제공자 쪽 연결 끊기 요청을 모아 둔다 */
class FakeSocialUnlink : com.swacademy.interior.member.application.port.out.SocialUnlinkPort {
    val unlinked = mutableListOf<Pair<AuthProvider, String>>()
    override fun unlink(provider: AuthProvider, providerSubject: String) {
        unlinked += provider to providerSubject
    }
}

/** 보낸 메일을 모아 둔다. 테스트는 여기서 코드를 꺼낸다 */
class FakeMail : VerificationMailPort {
    val sent = mutableListOf<Triple<String, String, VerificationPurpose>>()
    override fun send(email: String, code: String, purpose: VerificationPurpose) {
        sent += Triple(email, code, purpose)
    }
    fun lastCode(): String = sent.last().second
}

/** 프로필 사진을 다루지 않는 테스트용 */
object NoAvatarStorage : AvatarStoragePort {
    override fun store(memberId: String, bytes: ByteArray): String = "avatars/$memberId.jpg"
    override fun read(path: String): StoredAvatar? = null
    override fun delete(path: String) = Unit
}
