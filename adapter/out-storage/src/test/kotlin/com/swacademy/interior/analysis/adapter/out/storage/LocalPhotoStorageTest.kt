package com.swacademy.interior.analysis.adapter.out.storage

import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class LocalPhotoStorageTest {

    @TempDir
    lateinit var temp: Path

    private fun storage() = LocalPhotoStorage(PhotoStorageProperties(temp.resolve("photos").toString()))

    private fun png(): PhotoUpload {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", out)
        return PhotoUpload("a.png", "image/png", out.toByteArray())
    }

    @Test
    fun `저장한 사진을 다시 읽을 수 있다`() {
        val storage = storage()
        val path = storage.store("a1", PhotoKind.ROOM, png())

        assertThat(storage.read(path)!!.contentType).isEqualTo("image/jpeg")
    }

    @Test
    fun `분석의 사진을 모두 지우면 폴더째 사라지고 다른 분석은 남는다`() {
        val storage = storage()
        val room = storage.store("a1", PhotoKind.ROOM, png())
        storage.store("a1", PhotoKind.MOOD, png())
        val other = storage.store("a2", PhotoKind.ROOM, png())

        storage.deleteAll("a1")

        assertThat(storage.read(room)).isNull()
        assertThat(Files.exists(temp.resolve("photos/a1"))).isFalse()
        assertThat(storage.read(other)).isNotNull()
    }

    @Test
    fun `없는 분석이나 저장소 밖을 가리키는 번호는 무시한다`() {
        val storage = storage()
        val outside = Files.createDirectories(temp.resolve("keep"))
        Files.writeString(outside.resolve("x.txt"), "keep")

        storage.deleteAll("nope")
        storage.deleteAll("../keep")
        storage.deleteAll("")

        assertThat(Files.exists(outside.resolve("x.txt"))).isTrue()
    }

    @Test
    fun `DB 경로가 예전 폴더를 가리켜도 지금 저장소 폴더의 같은 사진을 읽는다`() {
        val storage = storage()
        storage.store("a1", PhotoKind.ROOM, png())

        assertThat(storage.read("/old/project/data/photos/a1/room.jpg")).isNotNull()
        assertThat(storage.read("/old/project/data/photos/a2/room.jpg")).isNull()
    }

    @Test
    fun `저장소 밖 경로는 읽지 않는다`() {
        val outside = Files.writeString(temp.resolve("secret.jpg"), "x")

        assertThat(storage().read(outside.toString())).isNull()
    }
}
