package com.swacademy.interior.member.adapter.`in`.web

import com.swacademy.interior.member.application.port.`in`.SignInCommand
import com.swacademy.interior.member.application.port.`in`.SignInUseCase
import com.swacademy.interior.member.domain.AuthProvider
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

/**
 * 로컬 테스트 로그인. 카카오·구글 키 없이 보드 같은 회원 기능을 화면에서 확인하려고 둔다.
 * devlogin 프로필일 때만 빈이 만들어진다 (평소 실행과 운영에는 이 경로 자체가 없다).
 *
 * GET /dev/login?name=테스터 → 그 이름의 테스트 회원으로 가입·로그인 후 첫 화면으로
 * 같은 이름이면 같은 회원 (제공자 번호 = "dev:이름")
 */
@Profile("devlogin")
@RestController
class DevLoginController(
    private val signIn: SignInUseCase,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val contexts = HttpSessionSecurityContextRepository()

    init {
        log.warn("테스트 로그인(/dev/login)이 켜져 있습니다. 로컬에서만 쓰세요 (devlogin 프로필)")
    }

    @GetMapping("/dev/login")
    fun login(
        @RequestParam(defaultValue = "테스터") name: String,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): ResponseEntity<Void> {
        val member = signIn.signIn(SignInCommand(AuthProvider.DEV, "dev:$name", name))
        val principal = MemberPrincipal(member.id)
        val context = SecurityContextHolder.createEmptyContext().apply {
            authentication = UsernamePasswordAuthenticationToken(principal, null, principal.authorities)
        }
        request.getSession(false)?.let { request.changeSessionId() }  // 로그인 전 세션 번호를 이어 쓰지 않게
        SecurityContextHolder.setContext(context)
        contexts.saveContext(context, request, response)
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create("/?login=dev")).build()
    }
}
