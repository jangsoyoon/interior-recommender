package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.EmailAccountUseCase
import com.swacademy.interior.member.application.port.`in`.EmailSignUpCommand
import com.swacademy.interior.member.application.port.`in`.EmailVerificationUseCase
import com.swacademy.interior.member.application.port.`in`.PasswordResetCommand
import com.swacademy.interior.member.domain.Member
import com.swacademy.interior.member.domain.VerificationPurpose
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

/**
 * 이메일 가입·로그인.
 *
 *   POST /api/v1/auth/email/code            { email, purpose: SIGN_UP | PASSWORD_RESET }  → 204 (메일 발송)
 *   POST /api/v1/auth/email/verify          { email, purpose, code }                      → { verificationId }
 *   POST /api/v1/auth/email/password-reset  { verificationId, email, newPassword }        → 204
 *
 *   앱  POST /api/v1/auth/email/sign-up | sign-in      → { token, member }   (X-Auth-Token 세션)
 *   웹  POST /api/v1/auth/web/email/sign-up | sign-in  → member + Set-Cookie (WebLoginController 와 같은 쿠키 세션)
 */
@RestController
class EmailLoginController(
    private val verification: EmailVerificationUseCase,
    private val accounts: EmailAccountUseCase,
) {
    @PostMapping("/api/v1/auth/email/code")
    fun requestCode(@Valid @RequestBody body: EmailCodeRequest): ResponseEntity<Void> {
        verification.requestCode(body.email, body.purpose!!)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/api/v1/auth/email/verify")
    fun verify(@Valid @RequestBody body: EmailVerifyRequest): EmailVerifyResponse =
        EmailVerifyResponse(verification.verifyCode(body.email, body.purpose!!, body.code))

    @PostMapping("/api/v1/auth/email/password-reset")
    fun resetPassword(@Valid @RequestBody body: PasswordResetRequest): ResponseEntity<Void> {
        accounts.resetPassword(PasswordResetCommand(body.verificationId, body.email, body.newPassword))
        return ResponseEntity.noContent().build()
    }

    // ── 앱: 세션 번호를 본문으로 ──

    @PostMapping("/api/v1/auth/email/sign-up")
    fun appSignUp(@Valid @RequestBody body: EmailSignUpRequest, request: HttpServletRequest, response: HttpServletResponse): AppLoginResponse =
        appLogin(signUp(body), request, response)

    @PostMapping("/api/v1/auth/email/sign-in")
    fun appSignIn(@Valid @RequestBody body: EmailSignInRequest, request: HttpServletRequest, response: HttpServletResponse): AppLoginResponse =
        appLogin(accounts.signIn(body.email, body.password), request, response)

    // ── 웹: 쿠키 세션 ──

    @PostMapping("/api/v1/auth/web/email/sign-up")
    fun webSignUp(@Valid @RequestBody body: EmailSignUpRequest, request: HttpServletRequest, response: HttpServletResponse): MeResponse =
        webLogin(signUp(body), request, response)

    @PostMapping("/api/v1/auth/web/email/sign-in")
    fun webSignIn(@Valid @RequestBody body: EmailSignInRequest, request: HttpServletRequest, response: HttpServletResponse): MeResponse =
        webLogin(accounts.signIn(body.email, body.password), request, response)

    private fun signUp(body: EmailSignUpRequest): Member =
        accounts.signUp(EmailSignUpCommand(body.verificationId, body.email, body.password, body.nickname))

    private fun appLogin(member: Member, request: HttpServletRequest, response: HttpServletResponse) =
        AppLoginResponse(LoginSession.open(member.id, request, response), member.toResponse())

    private fun webLogin(member: Member, request: HttpServletRequest, response: HttpServletResponse): MeResponse {
        LoginSession.open(member.id, request, response)
        return member.toResponse()
    }
}

data class EmailCodeRequest(
    @field:NotBlank @field:Size(max = 254) val email: String,
    @field:NotNull val purpose: VerificationPurpose?,
)

data class EmailVerifyRequest(
    @field:NotBlank @field:Size(max = 254) val email: String,
    @field:NotNull val purpose: VerificationPurpose?,
    @field:NotBlank @field:Size(max = 10) val code: String,
)

data class EmailVerifyResponse(val verificationId: String)

data class EmailSignUpRequest(
    @field:NotBlank val verificationId: String,
    @field:NotBlank @field:Size(max = 254) val email: String,
    @field:NotBlank @field:Size(max = 64) val password: String,
    @field:NotBlank @field:Size(max = 20) val nickname: String,
    /** 개인정보(이메일) 수집·이용 동의. 동의해야 가입된다 */
    @field:AssertTrue(message = "개인정보 수집·이용에 동의해야 가입할 수 있습니다") val agreePrivacy: Boolean = false,
)

data class EmailSignInRequest(
    @field:NotBlank @field:Size(max = 254) val email: String,
    @field:NotBlank @field:Size(max = 64) val password: String,
)

data class PasswordResetRequest(
    @field:NotBlank val verificationId: String,
    @field:NotBlank @field:Size(max = 254) val email: String,
    @field:NotBlank @field:Size(max = 64) val newPassword: String,
)
