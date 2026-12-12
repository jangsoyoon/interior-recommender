package com.swacademy.interior.analysis.adapter.out.storage

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class LocalAvatarStorageTest {

    @TempDir
    lateinit var temp: Path

    private fun storage(dir: String = "photos") = LocalAvatarStorage(PhotoStorageProperties(temp.resolve(dir).toString()))

    private fun jpeg(): ByteArray {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB), "jpg", out)
        return out.toByteArray()
    }

    @Test
    fun `avatars 아래 상대 경로를 돌려주고, 저장소 폴더를 옮겨도 그 경로와 예전 절대 경로로 읽는다`() {
        val path = storage().store("m1", jpeg())
        assertThat(path).startsWith("avatars/m1-").endsWith(".jpg")

        Files.move(temp.resolve("photos"), temp.resolve("moved"))
        val moved = storage("moved")
        assertThat(moved.read(path)).isNotNull()
        assertThat(moved.read("/old/project/data/photos/$path")).isNotNull()
    }

    @Test
    fun `저장소 밖은 읽지도 지우지도 않는다`() {
        val outside = Files.writeString(temp.resolve("keep.jpg"), "x")
        val storage = storage()

        assertThat(storage.read("../keep.jpg")).isNull()
        storage.delete("../keep.jpg")
        assertThat(Files.exists(outside)).isTrue()
    }
}
