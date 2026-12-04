package com.swacademy.interior.recommendation.adapter.out.embedding

import com.swacademy.interior.recommendation.domain.ProductId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path

class SpikeTasteAdapterTest {

    @TempDir
    lateinit var temp: Path

    /** 팀원 export 폴더와 같은 형식으로 작은 모델을 만든다 (2차원, 정규화하지 않은 값) */
    private fun export(name: String, version: String, rows: Map<String, Pair<Float, Float>>, score: String = "dot"): String {
        val dir = Files.createDirectories(temp.resolve(name))
        val buffer = ByteBuffer.allocate(rows.size * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        rows.values.forEach { (x, y) -> buffer.putFloat(x).putFloat(y) }
        Files.write(dir.resolve("item_emb.f32"), buffer.array())
        Files.writeString(dir.resolve("item_ids.txt"), rows.keys.joinToString("\n", postfix = "\n"))
        Files.writeString(dir.resolve("manifest.json"), """{"modelVersion": "$version", "dim": 2, "score": "$score", "normalized": false}""")
        return dir.toString()
    }

    private fun dining() = export("dining", "d1", mapOf("A" to (2f to 0f), "B" to (0f to 4f), "C" to (1f to 1f)))
    private fun room() = export("room", "r1", mapOf("BED1" to (1f to 0f), "BED2" to (0f to 1f)))

    private fun adapter(vararg dirs: String) = SpikeTasteAdapter(SpikeProperties(dirs = dirs.toList()))

    private fun ids(vararg s: String) = s.map(::ProductId)

    @Test
    fun `저장한 상품 벡터의 평균과 후보 벡터의 내적을 정규화 없이 돌려준다`() {
        val result = adapter(dining()).tasteScores(ids("A", "B"), ids("A", "B", "C"))  // 회원 벡터 = (1, 2)

        assertThat(result.scores[ProductId("A")]).isCloseTo(2.0, within(1e-9))
        assertThat(result.scores[ProductId("B")]).isCloseTo(8.0, within(1e-9))
        assertThat(result.scores[ProductId("C")]).isCloseTo(3.0, within(1e-9))
        assertThat(result.modelVersions).containsExactly("d1")
    }

    @Test
    fun `기준 상품과 후보의 코사인을 기준 상품이 있는 모델 안에서만 매긴다`() {
        val adapter = adapter(dining(), room())

        // A=(2,0): B=(0,4)와 직각 0, C=(1,1)과 45도 0.707 (길이는 보지 않는다). 다른 모델의 침대는 빠진다
        val result = adapter.pairScores(ProductId("A"), ids("B", "C", "BED1"))
        assertThat(result.scores[ProductId("B")]).isCloseTo(0.0, within(1e-9))
        assertThat(result.scores[ProductId("C")]).isCloseTo(Math.sqrt(0.5), within(1e-6))
        assertThat(result.scores).doesNotContainKey(ProductId("BED1"))
        assertThat(result.modelVersions).containsExactly("d1")

        // 기준 상품이 어느 모델에도 없으면 빈 결과
        assertThat(adapter.pairScores(ProductId("NONE"), ids("A")).isEmpty()).isTrue()
    }

    @Test
    fun `모델이 둘이면 각 모델 안에서만 저장한 상품과 후보를 비교한다`() {
        val adapter = adapter(dining(), room())

        // 다이닝 상품만 저장한 회원: 침대에는 점수가 없다
        val diningOnly = adapter.tasteScores(ids("A"), ids("C", "BED1"))
        assertThat(diningOnly.scores.keys).containsExactly(ProductId("C"))
        assertThat(diningOnly.modelVersions).containsExactly("d1")

        // 둘 다 저장한 회원: 침대는 저장한 침대(BED2)로만 매긴다
        val both = adapter.tasteScores(ids("A", "BED2"), ids("BED1", "BED2"))
        assertThat(both.scores[ProductId("BED1")]).isCloseTo(0.0, within(1e-9))
        assertThat(both.scores[ProductId("BED2")]).isCloseTo(1.0, within(1e-9))
        assertThat(both.modelVersions).containsExactly("r1")
    }

    @Test
    fun `벡터가 없는 상품은 빠지고, 저장한 상품에 벡터가 하나도 없으면 빈 결과`() {
        val adapter = adapter(dining())

        assertThat(adapter.tasteScores(ids("A"), ids("A", "NOPE")).scores.keys).containsExactly(ProductId("A"))
        assertThat(adapter.tasteScores(ids("NOPE"), ids("A")).isEmpty()).isTrue()
    }

    @Test
    fun `폴더가 없거나 점수 방식이 내적이 아닌 모델은 쓰지 않는다`() {
        assertThat(SpikeTasteAdapter(SpikeProperties()).isEnabled()).isFalse()
        assertThat(adapter(temp.resolve("nope").toString()).isEnabled()).isFalse()

        val cosine = export("cos", "c1", mapOf("A" to (1f to 0f)), score = "cosine")
        assertThat(adapter(cosine).isEnabled()).isFalse()
        assertThat(adapter(cosine, room()).isEnabled()).isTrue()
    }

    @Test
    fun `예전 설정 이름(dir)과 빈 값도 받아 준다`() {
        val props = SpikeProperties(dirs = listOf("", " "), dir = dining())

        assertThat(props.allDirs()).hasSize(1)
        assertThat(SpikeTasteAdapter(props).isEnabled()).isTrue()
    }
}
