package com.swacademy.interior

import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.board.application.port.`in`.AddInspirationPhotoCommand
import com.swacademy.interior.board.application.port.`in`.CreateBoardCommand
import com.swacademy.interior.board.application.port.`in`.InspirationPhotoUseCase
import com.swacademy.interior.board.application.port.`in`.ManageBoardUseCase
import com.swacademy.interior.board.application.port.`in`.ViewBoardUseCase
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.PhotoCredit
import com.swacademy.interior.member.application.port.`in`.DemoMemberCommand
import com.swacademy.interior.member.application.port.`in`.DemoMemberUseCase
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.Base64

/**
 * 집구경 시드 보드: interior-data/scripts/seed_boards.py 가 만든 <INTERIOR_SEED_DIR>/boards/boards.json 으로
 * 시연용 가상 회원의 공개 추구미 보드를 만든다. 사진은 분석(가구·스타일)에 넘기고, 화면에는 Unsplash 원본 주소와 작가를 보여 준다.
 * 이미 같은 제목의 보드가 있으면 건너뛴다 (여러 번 떠도 같은 결과). 가상 회원 비밀번호는 무작위로 만들고 남기지 않는다
 */
@Component
class InspirationBoardSeeder(
    private val members: DemoMemberUseCase,
    private val boards: ManageBoardUseCase,
    private val views: ViewBoardUseCase,
    private val photos: InspirationPhotoUseCase,
    @Value("\${interior.seed.dir:}") private val seedDir: String,
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)
    private val random = SecureRandom()

    override fun run(args: ApplicationArguments) {
        if (seedDir.isBlank()) return
        val dir = Path.of(seedDir).resolve("boards")
        val file = dir.resolve("boards.json")
        if (!Files.isRegularFile(file)) return
        val root = JsonMapper.builder().build().readTree(Files.readString(file))
        var created = 0
        for (b in root.path("boards")) {
            val title = b.path("title").asString()
            val owner = b.path("owner").asString()
            runCatching {
                val member = members.register(DemoMemberCommand(emailOf(owner), password(), owner))
                if (views.myBoards(member.id).any { it.board.title == title }) return@runCatching
                val board = boards.create(CreateBoardCommand(member.id, BoardKind.INSPIRATION, title))
                for (p in b.path("photos")) {
                    val bytes = Files.readAllBytes(dir.resolve(p.path("file").asString()))
                    val credit = PhotoCredit(p.path("url").asString(), p.path("creditName").asString(), p.path("creditUrl").asString(), p.path("photoUrl").asString())
                    photos.add(AddInspirationPhotoCommand(member.id, board.id, PhotoUpload(p.path("file").asString(), "image/jpeg", bytes), credit))
                }
                boards.publish(member.id, board.id)
                created++
            }.onFailure { log.warn("시드 보드를 만들지 못했어요: {} ({})", title, it.message) }
        }
        if (created > 0) log.info("집구경 시드 보드 {}개를 만들었어요 (사진 분석은 워커가 이어서 해요)", created)
    }

    /** 닉네임마다 고정된 시연용 이메일 (실제로 메일을 보내지 않는 .test 도메인) */
    private fun emailOf(nickname: String): String =
        "editor-" + Integer.toHexString(nickname.hashCode()).padStart(8, '0') + "@roomate.test"

    private fun password(): String {
        val bytes = ByteArray(18).also(random::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) + "!a1"
    }
}
