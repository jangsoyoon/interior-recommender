package com.swacademy.interior.member.adapter.out.mail

import com.swacademy.interior.member.application.port.out.MailDeliveryFailed
import com.swacademy.interior.member.application.port.out.VerificationMailPort
import com.swacademy.interior.member.domain.VerificationPurpose
import jakarta.mail.internet.InternetAddress
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.mail.javamail.MimeMessageHelper
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import jakarta.annotation.PreDestroy

@ConfigurationProperties(prefix = "interior.mail")
data class MailProperties(
    /** 보내는 주소. 비우면 SMTP 계정(spring.mail.username)으로 보낸다 */
    val from: String = "",
    val fromName: String = "룸메이트",
)

@Configuration
@EnableConfigurationProperties(MailProperties::class)
class MailConfig

/**
 * 인증 코드 메일. 제목·본문은 목적(가입·재설정)마다 다르다. 코드 외의 개인정보는 넣지 않는다.
 *
 * 메일 서버(SMTP) 응답은 몇 초 걸리므로 요청을 붙잡지 않는다: 코드 저장(트랜잭션)이 끝나면 바로 응답하고,
 * 메일은 뒤에서 보낸다. 실패하면 로그에 남기고, 사용자는 1분 뒤 "다시 보내기"로 새 코드를 받는다.
 * 저장이 취소되면(롤백) 메일도 보내지 않는다.
 *
 * SMTP 호스트(spring.mail.host)가 비어 있으면 메일 대신 서버 로그에 코드를 찍는다.
 * 로컬 개발에서 메일 계정 없이 가입을 시험하기 위한 것이고, 운영에서는 반드시 SMTP를 설정한다.
 */
@Component
class SmtpVerificationMail(
    private val sender: ObjectProvider<JavaMailSender>,
    private val properties: MailProperties,
    @Value("\${spring.mail.host:}") private val host: String,
    @Value("\${spring.mail.username:}") private val username: String,
) : VerificationMailPort {
    private val log = LoggerFactory.getLogger(javaClass)
    private val executor: ExecutorService = Executors.newVirtualThreadPerTaskExecutor()

    @PreDestroy
    fun close() = executor.shutdown()

    init {
        if (host.isBlank()) log.warn("SMTP 설정이 없어 인증 코드를 메일 대신 서버 로그에 찍습니다 (INTERIOR_MAIL_HOST). 로컬에서만 쓰세요")
    }

    override fun send(email: String, code: String, purpose: VerificationPurpose) {
        val mailSender = sender.ifAvailable
        if (host.isBlank() || mailSender == null) {
            log.warn("[메일 대신 로그] {} 인증 코드 {} → {}", purpose, code, email)
            return
        }
        afterCommit { executor.execute { deliver(mailSender, email, code, purpose) } }
    }

    /** 트랜잭션 안이면 커밋된 뒤에, 아니면 바로 */
    private fun afterCommit(action: () -> Unit) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return action()
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = action()
        })
    }

    private fun deliver(mailSender: JavaMailSender, email: String, code: String, purpose: VerificationPurpose) {
        val content = VerificationMailContent.of(code, purpose)
        try {
            val message = mailSender.createMimeMessage()
            // 텍스트 + HTML 두 가지 본문을 함께 담으려면 multipart 여야 한다
            MimeMessageHelper(message, true, "UTF-8").apply {
                setFrom(InternetAddress(properties.from.ifBlank { username }, properties.fromName, "UTF-8"))
                setTo(email)
                setSubject(content.subject)
                setText(content.text, content.html)
            }
            mailSender.send(message)
        } catch (e: Exception) {
            // 계정·앱 비밀번호 오류(AuthenticationFailedException), 연결 실패 등. 받는 주소는 로그에 남기지 않는다
            log.error("인증 메일 발송 실패 ({})", purpose, MailDeliveryFailed(e))
        }
    }
}

/** 메일 제목·본문 (텍스트와 HTML 둘 다. HTML을 못 보는 메일 앱은 텍스트를 쓴다) */
data class VerificationMailContent(val subject: String, val text: String, val html: String) {
    companion object {
        fun of(code: String, purpose: VerificationPurpose): VerificationMailContent {
            val (title, action) = when (purpose) {
                VerificationPurpose.SIGN_UP -> "룸메이트 이메일 인증 코드" to "이메일 인증"
                VerificationPurpose.PASSWORD_RESET -> "룸메이트 비밀번호 재설정 코드" to "비밀번호 재설정"
            }
            val text = """
                |$action 코드: $code
                |
                |10분 안에 룸메이트 화면에 입력해 주세요.
                |직접 요청하지 않았다면 이 메일은 무시해도 됩니다.
            """.trimMargin()
            val html = """
                <div style="font-family:sans-serif;max-width:420px;margin:0 auto;padding:24px;color:#4a2e2b">
                  <h2 style="color:#c0403a;margin:0 0 16px">룸메이트</h2>
                  <p>$action 코드입니다. 10분 안에 화면에 입력해 주세요.</p>
                  <p style="font-size:32px;font-weight:700;letter-spacing:8px;margin:24px 0">$code</p>
                  <p style="color:#75625f;font-size:13px">직접 요청하지 않았다면 이 메일은 무시해도 됩니다.</p>
                </div>
            """.trimIndent()
            return VerificationMailContent(title, text, html)
        }
    }
}
