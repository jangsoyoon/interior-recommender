package com.swacademy.interior

import com.swacademy.interior.member.application.port.`in`.DemoMemberCommand
import com.swacademy.interior.member.application.port.`in`.DemoMemberUseCase
import com.swacademy.interior.recommendation.application.port.`in`.ReviewerAccountUseCase
import com.swacademy.interior.recommendation.domain.ReviewerKey
import com.swacademy.interior.recommendation.domain.ReviewerModel
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path

/**
 * 시연 회원 만들기. 서버가 뜰 때 interior.demo-accounts.file(interior-data scripts/demo_accounts.py 결과)을 읽어
 * 줄마다 이메일 회원을 만들고(회원 맥락) 학습 데이터 리뷰어를 연결한다(추천 맥락). 두 맥락을 모두 아는 실행 모듈에 둔다.
 *
 * 파일: model,reviewer_id,email,nickname,password (첫 줄 머리글)
 * 여러 번 떠도 같다: 이미 있는 이메일은 그 회원 그대로(비밀번호 안 바뀜), 이미 있는 연결은 그대로.
 * 비밀번호는 해시만 DB 에 남고, 로그에는 이메일만 남긴다.
 */
@Component
class DemoAccountSeeder(
    private val demoMembers: DemoMemberUseCase,
    private val reviewerAccounts: ReviewerAccountUseCase,
    @Value("\${interior.demo-accounts.file:}") private val file: String,
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun run(args: ApplicationArguments) {
        if (file.isBlank()) return
        val path = Path.of(file)
        if (!Files.isRegularFile(path)) {
            log.warn("시연 회원 파일이 없습니다: {}", path)
            return
        }
        val rows = Files.readAllLines(path).drop(1).filter { it.isNotBlank() }
        var ok = 0
        rows.forEachIndexed { index, line ->
            val cols = line.split(',').map { it.trim() }
            if (cols.size != COLUMNS) {
                log.warn("시연 회원 {}번째 줄: 칸이 {}개여야 합니다", index + 2, COLUMNS)
                return@forEachIndexed
            }
            val (model, reviewerId, email, nickname, password) = cols
            runCatching {
                val reviewer = ReviewerKey(ReviewerModel.of(model) ?: error("모델은 dining/room 이어야 합니다"), reviewerId)
                val member = demoMembers.register(DemoMemberCommand(email, password, nickname))
                reviewerAccounts.link(member.id, reviewer)
            }.onSuccess { ok++ }
                .onFailure { log.warn("시연 회원 {} 를 만들지 못했습니다: {}", email, it.message) }
        }
        log.info("시연 회원 {}/{}명 준비 ({} — 비밀번호는 이 파일에만 있습니다)", ok, rows.size, path)
    }

    companion object {
        private const val COLUMNS = 5
    }
}
