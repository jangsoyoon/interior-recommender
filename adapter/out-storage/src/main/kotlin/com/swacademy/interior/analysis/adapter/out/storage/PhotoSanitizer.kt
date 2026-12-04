package com.swacademy.interior.analysis.adapter.out.storage

import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.ExifIFD0Directory
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/**
 * 업로드 사진을 다시 그려서 JPEG로 저장한다. 원본 파일의 메타데이터(EXIF·XMP·ICC 등)는 하나도 옮기지 않는다.
 *
 * 왜: 폰으로 찍은 방 사진에는 촬영 위치(GPS)가 들어 있는 경우가 많다. 보드를 공개하면 집 주소가 드러날 수 있다.
 * 순서: ① EXIF 회전 정보를 읽고 → ② 픽셀만 읽어 → ③ 바로 세우고(회전·뒤집기) → ④ 크면 줄이고 → ⑤ 메타데이터 없이 JPEG로 쓴다.
 * 회전을 먼저 적용하는 이유: 폰 사진은 픽셀은 옆으로 누운 채 "돌려서 보라"는 정보만 EXIF에 있어서,
 * EXIF만 지우면 사진이 누워 버린다.
 */
object PhotoSanitizer {
    /** 긴 변 최대 길이. 분석·화면 모두 이 정도면 충분하고, 원본(4000px 이상)을 그대로 두지 않는다 */
    const val MAX_SIDE = 2048
    private const val JPEG_QUALITY = 0.9f

    fun sanitize(bytes: ByteArray): ByteArray {
        val orientation = orientationOf(bytes)
        val decoded = ImageIO.read(ByteArrayInputStream(bytes))
            ?: throw IllegalArgumentException("사진을 읽을 수 없습니다 (JPEG·PNG·WebP만 올릴 수 있어요)")
        val upright = applyOrientation(toRgb(decoded), orientation)
        return writeJpeg(shrink(upright))
    }

    /** EXIF Orientation (1~8). 없거나 읽을 수 없으면 1 (그대로) */
    internal fun orientationOf(bytes: ByteArray): Int = runCatching {
        ImageMetadataReader.readMetadata(ByteArrayInputStream(bytes))
            .getFirstDirectoryOfType(ExifIFD0Directory::class.java)
            ?.getInt(ExifIFD0Directory.TAG_ORIENTATION)
    }.getOrNull() ?: 1

    /** 투명 배경(PNG·WebP)은 흰 바탕에 그린다. JPEG는 투명을 담을 수 없어서 */
    private fun toRgb(src: BufferedImage): BufferedImage {
        if (src.type == BufferedImage.TYPE_INT_RGB) return src
        val rgb = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_RGB)
        rgb.createGraphics().apply {
            color = Color.WHITE
            fillRect(0, 0, src.width, src.height)
            drawImage(src, 0, 0, null)
            dispose()
        }
        return rgb
    }

    /** EXIF Orientation 2~8을 픽셀에 적용한다 (1은 그대로) */
    internal fun applyOrientation(src: BufferedImage, orientation: Int): BufferedImage {
        if (orientation !in 2..8) return src
        val w = src.width.toDouble()
        val h = src.height.toDouble()
        val swap = orientation >= 5  // 5~8은 90도 회전이 들어가 가로·세로가 바뀐다
        val t = AffineTransform()
        when (orientation) {
            2 -> { t.translate(w, 0.0); t.scale(-1.0, 1.0) }
            3 -> { t.translate(w, h); t.rotate(Math.PI) }
            4 -> { t.translate(0.0, h); t.scale(1.0, -1.0) }
            5 -> { t.rotate(-Math.PI / 2); t.scale(-1.0, 1.0) }
            6 -> { t.translate(h, 0.0); t.rotate(Math.PI / 2) }
            7 -> { t.scale(-1.0, 1.0); t.translate(-h, 0.0); t.translate(0.0, w); t.rotate(3 * Math.PI / 2) }
            8 -> { t.translate(0.0, w); t.rotate(3 * Math.PI / 2) }
        }
        val out = BufferedImage(if (swap) src.height else src.width, if (swap) src.width else src.height, BufferedImage.TYPE_INT_RGB)
        out.createGraphics().apply {
            drawImage(src, t, null)
            dispose()
        }
        return out
    }

    private fun shrink(src: BufferedImage): BufferedImage {
        val longSide = maxOf(src.width, src.height)
        if (longSide <= MAX_SIDE) return src
        val scale = MAX_SIDE.toDouble() / longSide
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        out.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            drawImage(src, 0, 0, w, h, null)
            dispose()
        }
        return out
    }

    /** 메타데이터 없이 픽셀만 JPEG로 쓴다 (IIOImage 의 metadata 를 null 로) */
    private fun writeJpeg(image: BufferedImage): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = JPEG_QUALITY
            }
            writer.write(null, IIOImage(image, null, null), param)
        }
        writer.dispose()
        return out.toByteArray()
    }
}
