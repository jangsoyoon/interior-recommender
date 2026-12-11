package com.swacademy.interior.recommendation.adapter.out.embedding

import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ReviewerModel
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

    /** 팀원 텍스트 투영 export 와 같은 형식 (item_text_emb.f32, 길이 1, score cosine) */
    private fun textExport(name: String, version: String, rows: Map<String, Pair<Float, Float>>): String {
        val dir = Files.createDirectories(temp.resolve(name))
        val buffer = ByteBuffer.allocate(rows.size * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        rows.values.forEach { (x, y) ->
            val n = Math.sqrt((x * x + y * y).toDouble()).toFloat()
            buffer.putFloat(x / n).putFloat(y / n)
        }
        Files.write(dir.resolve("item_text_emb.f32"), buffer.array())
        Files.writeString(dir.resolve("item_ids.txt"), rows.keys.joinToString("\n", postfix = "\n"))
        Files.writeString(
            dir.resolve("manifest.json"),
            """{"modelVersion": "$version", "vector": "상품 프로필 텍스트의 투영 벡터", "score": "cosine", "dim": 2, "items": {"vectors": "item_text_emb.f32", "ids": "item_ids.txt", "rows": ${rows.size}}}""",
        )
        return dir.toString()
    }

    private fun withText(learned: List<String>, text: List<String>) =
        SpikeTasteAdapter(SpikeProperties(dirs = learned, textDirs = text))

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
    fun `학습 벡터가 후보를 충분히 덮으면 어울림은 학습 벡터로 매긴다`() {
        val text = textExport("text", "d1", mapOf("A" to (1f to 0f), "B" to (1f to 0f), "C" to (0f to 1f)))
        val adapter = withText(listOf(dining()), listOf(text))

        val result = adapter.pairScores(ProductId("A"), ids("B", "C"))

        assertThat(result.modelVersions).containsExactly("d1")
        assertThat(result.scores[ProductId("B")]).isCloseTo(0.0, within(1e-9))  // 학습 벡터로는 A 와 B 가 직각
    }

    @Test
    fun `기준 상품이나 후보가 학습 벡터에 없으면 텍스트 투영 벡터로 매긴다`() {
        // 새 상품 N1~N3 은 학습 벡터가 없고, 사진 글 투영 벡터만 있다
        val text = textExport(
            "text", "d1",
            mapOf("A" to (1f to 0f), "N1" to (2f to 0f), "N2" to (0f to 3f), "N3" to (1f to 1f)),
        )
        val adapter = withText(listOf(dining()), listOf(text))

        val newAnchor = adapter.pairScores(ProductId("N1"), ids("N2", "N3"))
        assertThat(newAnchor.modelVersions).containsExactly("d1-text")
        assertThat(newAnchor.scores[ProductId("N3")]).isCloseTo(Math.sqrt(0.5), within(1e-6))

        // 기준 상품 A 는 학습 벡터에도 있지만 후보 셋 중 C 하나만 덮어서 텍스트 투영으로 매긴다. 두 종류를 섞지 않는다
        val mostlyNew = adapter.pairScores(ProductId("A"), ids("N1", "N2", "C"))
        assertThat(mostlyNew.modelVersions).containsExactly("d1-text")
        assertThat(mostlyNew.scores.keys).containsExactlyInAnyOrder(ProductId("N1"), ProductId("N2"))
    }

    @Test
    fun `어느 모델도 후보를 절반 이상 덮지 못하면 더 많이 덮는 모델을 쓴다`() {
        val text = textExport("text", "d1", mapOf("A" to (1f to 0f), "N1" to (1f to 0f)))
        val adapter = withText(listOf(dining()), listOf(text))

        // 후보 5개 중 학습 벡터는 B, C 두 개, 텍스트는 N1 하나를 덮음
        val result = adapter.pairScores(ProductId("A"), ids("B", "C", "N1", "X", "Y"))
        assertThat(result.modelVersions).containsExactly("d1")
        assertThat(result.scores).hasSize(2)
    }

    @Test
    fun `텍스트 투영 모델은 회원 취향에 쓰지 않고 점수 방식이 맞아야 읽는다`() {
        val text = textExport("text", "d1", mapOf("A" to (1f to 0f), "B" to (0f to 1f)))
        val textOnly = withText(emptyList(), listOf(text))

        assertThat(textOnly.isEnabled()).isTrue()
        assertThat(textOnly.tasteScores(ids("A"), ids("B")).isEmpty()).isTrue()
        // 학습 벡터 폴더(score dot)를 텍스트 자리에 넣으면 건너뛴다
        assertThat(withText(emptyList(), listOf(dining())).isEnabled()).isFalse()
    }

    @Test
    fun `예전 설정 이름(dir)과 빈 값도 받아 준다`() {
        val props = SpikeProperties(dirs = listOf("", " "), dir = dining())

        assertThat(props.allDirs()).hasSize(1)
        assertThat(SpikeTasteAdapter(props).isEnabled()).isTrue()
    }

    /** export 폴더에 사용자 벡터(user_emb.f32 + user_ids.txt)를 더한다 */
    private fun withUsers(dir: String, users: Map<String, Pair<Float, Float>>, dataset: String): String {
        val path = Path.of(dir)
        val buffer = ByteBuffer.allocate(users.size * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        users.values.forEach { (x, y) -> buffer.putFloat(x).putFloat(y) }
        Files.write(path.resolve("user_emb.f32"), buffer.array())
        Files.writeString(path.resolve("user_ids.txt"), users.keys.joinToString("\n", postfix = "\n"))
        val manifest = Files.readString(path.resolve("manifest.json")).replace("{", "{\"dataset\": \"$dataset\", ")
        Files.writeString(path.resolve("manifest.json"), manifest)
        return dir
    }

    @Test
    fun `리뷰어의 사용자 벡터로 그 모델의 모든 상품을 내적 순으로 매기고, 제외할 상품은 뺀다`() {
        val dir = withUsers(dining(), mapOf("U1" to (1f to 0f)), "interior_dining_v3")
        val adapter = adapter(dir)

        val top = adapter.topFor(ReviewerModel.DINING, "U1", limit = 2, exclude = setOf(ProductId("A")))

        // A(2,0)=2 는 제외, C(1,1)=1, B(0,4)=0
        assertThat(top.items.map { it.first.value }).containsExactly("C", "B")
        assertThat(top.items.first().second).isCloseTo(1.0, within(1e-6))
        assertThat(top.modelVersion).isEqualTo("d1")
    }

    @Test
    fun `리뷰어가 없거나 다른 모델(방)로 물으면 빈 결과`() {
        val adapter = adapter(withUsers(dining(), mapOf("U1" to (1f to 0f)), "interior_dining_v3"))

        assertThat(adapter.topFor(ReviewerModel.ROOM, "U1", 5, emptySet()).items).isEmpty()
        assertThat(adapter.topFor(ReviewerModel.DINING, "NOBODY", 5, emptySet()).items).isEmpty()
    }

    @Test
    fun `취향이 비슷한 리뷰어는 사용자 벡터 코사인 순이고 자기 자신은 빠진다`() {
        val users = mapOf("U1" to (1f to 0f), "NEAR" to (3f to 1f), "FAR" to (0f to 1f), "MID" to (1f to 1f))
        val adapter = adapter(withUsers(dining(), users, "interior_dining_v3"))

        val similar = adapter.similarReviewers(ReviewerModel.DINING, "U1", limit = 2)

        assertThat(similar.map { it.first }).containsExactly("NEAR", "MID")
        assertThat(similar.first().second).isCloseTo(3 / Math.sqrt(10.0), within(1e-6))
        assertThat(adapter.similarReviewers(ReviewerModel.ROOM, "U1", 2)).isEmpty()
    }

    @Test
    fun `학습된 사용자 벡터로 그 모델 안의 후보만 매긴다`() {
        val adapter = adapter(withUsers(dining(), mapOf("U1" to (1f to 2f)), "interior_dining_v3"), room())

        val scores = adapter.userScores(ReviewerModel.DINING, "U1", ids("A", "B", "BED1", "NOPE"))

        // A(2,0)=2, B(0,4)=8, 방 상품 BED1 은 다른 모델이라 빠진다
        assertThat(scores.scores).containsOnlyKeys(ProductId("A"), ProductId("B"))
        assertThat(scores.scores[ProductId("B")]).isCloseTo(8.0, within(1e-6))
        assertThat(scores.modelVersions).containsExactly("d1")
        assertThat(adapter.userScores(ReviewerModel.ROOM, "U1", ids("BED1")).isEmpty()).isTrue()
    }
}
