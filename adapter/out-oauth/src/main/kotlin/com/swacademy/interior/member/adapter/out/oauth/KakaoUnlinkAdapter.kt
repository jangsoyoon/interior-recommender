package com.swacademy.interior.member.adapter.out.oauth

import com.swacademy.interior.member.application.port.out.SocialUnlinkPort
import com.swacademy.interior.member.domain.AuthProvider
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@ConfigurationProperties(prefix = "interior.kakao")
data class KakaoAdminProperties(
    /** 카카오 어드민 키. 서버에서만 쓰는 비밀 값 (환경 변수로만). 비우면 연결 끊기를 건너뛴다 */
    val adminKey: String = "",
)

@Configuration
@EnableConfigurationProperties(KakaoAdminProperties::class)
class KakaoAdminConfig

/**
 * 카카오 "연결 끊기" (POST kapi.kakao.com/v1/user/unlink).
 * 우리는 사용자의 카카오 토큰을 저장하지 않으므로, 어드민 키로 카카오 회원 번호를 지정해서 끊는다.
 *
 * 탈퇴·연결 끊기가 DB에 확정(커밋)된 뒤에, 요청을 붙잡지 않게 별도 스레드에서 부른다.
 * 실패해도(키 없음, 이미 끊김, 카카오 장애) 우리 쪽 처리는 그대로 두고 로그만 남긴다.
 */
@Component
class KakaoUnlinkAdapter(
    private val properties: KakaoAdminProperties,
) : SocialUnlinkPort, DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)
    private val executor: ExecutorService = Executors.newVirtualThreadPerTaskExecutor()

    private val client = RestClient.builder()
        .baseUrl("https://kapi.kakao.com")
        .requestFactory(SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(Duration.ofSeconds(3))
            setReadTimeout(Duration.ofSeconds(5))
        })
        .build()

    init {
        if (properties.adminKey.isBlank()) log.warn("카카오 어드민 키가 없어 탈퇴·연결 끊기 때 카카오 쪽 연결은 끊지 않습니다 (INTERIOR_KAKAO_ADMIN_KEY)")
    }

    override fun destroy() = executor.shutdown()

    override fun unlink(provider: AuthProvider, providerSubject: String) {
        if (provider != AuthProvider.KAKAO) return // 구글 등은 끊을 연결이 없다
        if (properties.adminKey.isBlank()) return
        afterCommit { executor.execute { call(providerSubject) } }
    }

    private fun call(kakaoUserId: String) {
        try {
            client.post().uri("/v1/user/unlink")
                .header(HttpHeaders.AUTHORIZATION, "KakaoAK ${properties.adminKey}")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(unlinkForm(kakaoUserId))
                .retrieve()
                .toBodilessEntity()
            log.info("카카오 연결 끊기 완료")
        } catch (e: Exception) {
            // 이미 끊긴 사용자(-101 등), 어드민 키 오류, 카카오 장애. 카카오 회원 번호는 로그에 남기지 않는다
            log.warn("카카오 연결 끊기 실패: {}", e.message)
        }
    }

    /** 트랜잭션 안이면 커밋된 뒤에, 아니면 바로 */
    private fun afterCommit(action: () -> Unit) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return action()
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = action()
        })
    }

    companion object {
        /** 어드민 키로 끊을 때는 대상 회원 번호를 함께 보낸다 */
        fun unlinkForm(kakaoUserId: String) = LinkedMultiValueMap<String, String>().apply {
            add("target_id_type", "user_id")
            add("target_id", kakaoUserId)
        }
    }
}
