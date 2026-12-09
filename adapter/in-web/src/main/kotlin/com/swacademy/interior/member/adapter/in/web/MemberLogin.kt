package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.SignInCommand
import com.swacademy.interior.member.application.port.`in`.SignInUseCase
import com.swacademy.interior.member.domain.AuthProvider
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.user.OAuth2User
import org.springframework.stereotype.Component
import java.io.Serializable

/**
 * 로그인한 회원. 세션에는 회원 번호만 둔다.
 * 제공자가 준 원본 정보(카카오 프로필 등)는 회원 가입·로그인에만 쓰고 세션에 남기지 않는다.
 */
data class MemberPrincipal(val memberId: String) : OAuth2User, Serializable {
    override fun getName(): String = memberId

    override fun getAttributes(): Map<String, Any> = mapOf("memberId" to memberId)

    override fun getAuthorities(): Collection<GrantedAuthority> = listOf(SimpleGrantedAuthority("ROLE_MEMBER"))

    /** 행동 기록에 남기는 가명 키 (Member.interactionKey()와 같은 규칙) */
    fun interactionKey(): String = "m_$memberId"
}

/** 제공자 응답에서 회원 번호와 닉네임을 꺼낸다. 제공자마다 모양이 달라서 여기 한곳에 모은다 */
internal object ProviderProfile {
    fun providerOf(registrationId: String): AuthProvider? = when (registrationId.lowercase()) {
        "kakao" -> AuthProvider.KAKAO
        "google" -> AuthProvider.GOOGLE
        else -> null
    }

    /**
     * 카카오: { "id": 123, "properties": { "nickname" }, "kakao_account": { "profile": { "nickname" } } }
     * 구글:   { "sub": "...", "name": "..." }
     */
    fun extract(provider: AuthProvider, attributes: Map<String, Any?>): Pair<String, String?> = when (provider) {
        AuthProvider.KAKAO -> {
            val properties = attributes["properties"] as? Map<*, *>
            val profile = (attributes["kakao_account"] as? Map<*, *>)?.get("profile") as? Map<*, *>
            val nickname = (properties?.get("nickname") ?: profile?.get("nickname")) as? String
            attributes["id"].toString() to nickname
        }
        AuthProvider.GOOGLE -> (attributes["sub"] as String) to (attributes["name"] as? String)
        AuthProvider.DEV, AuthProvider.EMAIL -> error("간편 로그인 제공자가 아닙니다: $provider")
    }
}

/**
 * Spring Security가 제공자에서 사용자 정보를 받아 오면(카카오 user/me, 구글 userinfo),
 * 그걸로 SignInUseCase를 불러 우리 회원으로 바꾼다. 처음이면 가입된다.
 */
@Component
class MemberOAuth2UserService(
    private val signIn: SignInUseCase,
) : DefaultOAuth2UserService() {

    override fun loadUser(userRequest: OAuth2UserRequest): OAuth2User {
        val registrationId = userRequest.clientRegistration.registrationId
        val provider = ProviderProfile.providerOf(registrationId)
            ?: throw OAuth2AuthenticationException(OAuth2Error("unsupported_provider", "지원하지 않는 로그인입니다: $registrationId", null))
        val raw = super.loadUser(userRequest)
        val (subject, nickname) = ProviderProfile.extract(provider, raw.attributes)
        val member = signIn.signIn(SignInCommand(provider, subject, nickname))
        return MemberPrincipal(member.id)
    }
}
