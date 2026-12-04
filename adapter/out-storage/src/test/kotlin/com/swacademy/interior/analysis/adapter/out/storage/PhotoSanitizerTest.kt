package com.swacademy.interior.analysis.adapter.out.storage

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class PhotoSanitizerTest {

    /** 가로 40 × 세로 20 짜리 JPEG (EXIF 없음) */
    private fun plainJpeg(width: Int = 40, height: Int = 20): ByteArray {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "jpeg", out)
        return out.toByteArray()
    }

    /**
     * JPEG 맨 앞(SOI 바로 뒤)에 EXIF(APP1) 조각을 끼워 넣는다. 폰 사진처럼 회전 정보가 들어 있는 사진을 흉내 낸다.
     * TIFF 구조: "MM" + 42 + IFD0 위치(8) + 항목 1개(Orientation=0x0112, SHORT, 값) + 다음 IFD 없음
     */
    private fun withExifOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
        val tiff = byteArrayOf(
            0x4D, 0x4D, 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08,
            0x00, 0x01,
            0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, orientation.toByte(), 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
        )
        val payload = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val length = payload.size + 2
        val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + payload
        return jpeg.copyOfRange(0, 2) + app1 + jpeg.copyOfRange(2, jpeg.size)
    }

    private fun decode(bytes: ByteArray) = ImageIO.read(ByteArrayInputStream(bytes))!!

    private fun containsExif(bytes: ByteArray) = String(bytes, Charsets.ISO_8859_1).contains("Exif")

    @Test
    fun `EXIF 를 지운 JPEG 로 다시 저장한다`() {
        val withExif = withExifOrientation(plainJpeg(), 1)
        assertThat(containsExif(withExif)).isTrue()

        val clean = PhotoSanitizer.sanitize(withExif)

        assertThat(containsExif(clean)).isFalse()
        assertThat(clean.copyOfRange(0, 2)).containsExactly(0xFF.toByte(), 0xD8.toByte())  // JPEG
    }

    @Test
    fun `폰 사진의 회전 정보를 지우기 전에 적용해서 사진이 눕지 않는다`() {
        val rotated = withExifOrientation(plainJpeg(width = 40, height = 20), 6)  // 6 = 시계 방향 90도로 돌려서 보기
        assertThat(PhotoSanitizer.orientationOf(rotated)).isEqualTo(6)

        val clean = decode(PhotoSanitizer.sanitize(rotated))

        assertThat(clean.width).isEqualTo(20)
        assertThat(clean.height).isEqualTo(40)
    }

    @Test
    fun `큰 사진은 긴 변을 2048 로 줄인다`() {
        val clean = decode(PhotoSanitizer.sanitize(plainJpeg(width = 4000, height = 1000)))

        assertThat(clean.width).isEqualTo(PhotoSanitizer.MAX_SIDE)
        assertThat(clean.height).isEqualTo(512)
    }

    @Test
    fun `투명 배경 PNG 도 JPEG 로 바꾼다`() {
        val png = ByteArrayOutputStream().also {
            ImageIO.write(BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB), "png", it)
        }.toByteArray()

        assertThat(decode(PhotoSanitizer.sanitize(png)).width).isEqualTo(10)
    }

    @Test
    fun `사진이 아니면 거절한다`() {
        assertThatThrownBy { PhotoSanitizer.sanitize("not an image".toByteArray()) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
