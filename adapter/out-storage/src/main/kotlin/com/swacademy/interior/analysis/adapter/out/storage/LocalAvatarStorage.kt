package com.swacademy.interior.analysis.adapter.out.storage

import com.swacademy.interior.member.application.port.out.AvatarStoragePort
import com.swacademy.interior.member.application.port.out.StoredAvatar
import org.springframework.stereotype.Component
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * 프로필 사진: {사진 저장소}/avatars/{회원번호}-{시각}.jpg. 파일 이름에 사용자 입력을 쓰지 않는다.
 * PhotoSanitizer 로 위치·촬영 정보를 지우고 바로 세운 뒤, 가운데를 정사각형으로 잘라 SIZE 픽셀로 줄인다
 */
@Component
class LocalAvatarStorage(
    properties: PhotoStorageProperties,
) : AvatarStoragePort {
    private val photoRoot: Path = Path.of(properties.root).toAbsolutePath().normalize()
    private val root: Path = photoRoot.resolve("avatars")

    override fun store(memberId: String, bytes: ByteArray): String {
        require(SAFE_ID.matches(memberId)) { "회원 번호 형식이 아닙니다" }
        val clean = PhotoSanitizer.sanitize(bytes)
        val square = squareJpeg(clean)
        Files.createDirectories(root)
        val file = root.resolve("$memberId-${System.currentTimeMillis()}.jpg")
        Files.write(file, square)
        return photoRoot.relativize(file).joinToString("/")   // avatars/{파일}: 저장소 폴더 기준 상대 경로
    }

    override fun read(path: String): StoredAvatar? {
        val file = inside(path) ?: return null
        if (!Files.isRegularFile(file)) return null
        return StoredAvatar(Files.readAllBytes(file), "image/jpeg")
    }

    override fun delete(path: String) {
        inside(path)?.let(Files::deleteIfExists)
    }

    /**
     * 저장소 폴더 바로 아래 파일만 (DB에 남은 경로가 무엇이든 밖은 열지 않음).
     * 상대 경로(avatars/{파일})는 사진 저장소 폴더 기준으로 찾는다.
     * 예전 절대 경로가 다른 폴더를 가리키면(폴더 이름을 바꿨거나 다른 컴퓨터에서 복원한 DB) 파일 이름만 떼어 지금 폴더에서 찾는다
     */
    private fun inside(path: String): Path? {
        val given = Path.of(path)
        val file = (if (given.isAbsolute) given else photoRoot.resolve(given)).normalize()
        if (file.parent == root) return file
        val name = file.fileName?.toString() ?: return null
        return root.resolve(name).normalize().takeIf { it.parent == root }
    }

    private fun squareJpeg(jpeg: ByteArray): ByteArray {
        val src = ImageIO.read(ByteArrayInputStream(jpeg)) ?: throw IllegalArgumentException("사진을 읽을 수 없습니다")
        val side = minOf(src.width, src.height)
        val cropped = src.getSubimage((src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.drawImage(cropped, 0, 0, SIZE, SIZE, null)
        g.dispose()
        return ByteArrayOutputStream().use { buf ->
            ImageIO.write(out, "jpg", buf)
            buf.toByteArray()
        }
    }

    companion object {
        private const val SIZE = 320
        private val SAFE_ID = Regex("^[A-Za-z0-9-]{1,64}$")
    }
}
