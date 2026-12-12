package com.swacademy.interior.analysis.adapter.out.storage

import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path

/**
 * {root}/{analysisId}/room.jpg 처럼 저장하고 저장소 폴더 기준 상대 경로({analysisId}/room.jpg)를 돌려준다.
 * DB에는 이 상대 경로가 남으므로 저장소 폴더를 옮기거나 다른 컴퓨터에서 DB를 복원해도 그대로 찾는다.
 * 파일 이름은 사용자 입력을 쓰지 않는다.
 * 저장 전에 PhotoSanitizer 로 다시 그려서 위치·촬영 정보를 지우므로, 저장되는 사진은 항상 메타데이터 없는 JPEG 다.
 */
@Component
class LocalPhotoStorage(
    properties: PhotoStorageProperties,
) : PhotoStoragePort {
    private val root: Path = Path.of(properties.root).toAbsolutePath().normalize()

    override fun store(analysisId: String, kind: PhotoKind, photo: PhotoUpload): String {
        val clean = PhotoSanitizer.sanitize(photo.bytes)
        val dir = Files.createDirectories(root.resolve(analysisId))
        val file = dir.resolve("${kind.fileStem}.jpg")
        Files.write(file, clean)
        return root.relativize(file).joinToString("/")
    }

    /** 저장소 폴더 안의 파일만 읽는다 (DB에 남은 경로가 무엇이든 폴더 밖은 열지 않음) */
    override fun read(path: String): StoredPhoto? {
        val file = locate(path) ?: return null
        return StoredPhoto(Files.readAllBytes(file), contentTypeOf(file))
    }

    /**
     * 상대 경로는 저장소 폴더 기준으로 찾는다.
     * 예전에 저장한 절대 경로가 저장소 폴더 밖이면(폴더 이름을 바꿨거나 다른 컴퓨터에서 복원한 DB)
     * 끝의 {분석번호}/{파일} 만 떼어 지금 저장소 폴더에서 찾는다. 어느 쪽이든 저장소 폴더 밖은 열지 않는다
     */
    private fun locate(path: String): Path? {
        val given = Path.of(path)
        val file = (if (given.isAbsolute) given else root.resolve(given)).normalize()
        if (file.startsWith(root)) return file.takeIf { Files.isRegularFile(it) }
        val name = file.fileName ?: return null
        val dir = file.parent?.fileName ?: return null
        val moved = root.resolve(dir.toString()).resolve(name.toString()).normalize()
        return moved.takeIf { it.parent?.parent == root && Files.isRegularFile(it) }
    }

    /** {root}/{analysisId} 폴더를 통째로 지운다. 번호가 저장소 폴더 밖을 가리키면(../ 등) 아무것도 하지 않는다 */
    override fun deleteAll(analysisId: String) {
        val dir = root.resolve(analysisId).normalize()
        if (dir == root || dir.parent != root || !Files.isDirectory(dir)) return
        Files.walk(dir).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }  // 파일을 먼저, 폴더를 마지막에
        }
    }

    /** 이 변경 전에 올린 사진은 png·webp 로 남아 있을 수 있다 */
    private fun contentTypeOf(file: Path): String = when (file.fileName.toString().substringAfterLast('.').lowercase()) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "image/jpeg"
    }
}

@ConfigurationProperties(prefix = "interior.photo-storage")
data class PhotoStorageProperties(
    val root: String = "./data/photos",
)

@Configuration
@EnableConfigurationProperties(PhotoStorageProperties::class)
class PhotoStorageConfig
