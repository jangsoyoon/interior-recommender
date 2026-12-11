package com.swacademy.interior.recommendation.adapter.out.embedding

import com.swacademy.interior.recommendation.application.port.out.ImageSimilarityPort
import com.swacademy.interior.recommendation.domain.ProductId
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * 미리 계산한 CLIP 이미지 임베딩으로 코사인 유사도를 구한다.
 * 벡터는 정규화되어 있어서 내적이 곧 코사인 유사도다.
 *
 * 2.4만 개 × 512차원(약 50MB)은 메모리에 올려도 충분하다.
 * 상품이 크게 늘어나면 PostgreSQL pgvector로 옮긴다 (포트 뒤라 이 어댑터만 교체).
 */
@Component
class InMemoryImageSimilarityAdapter(
    properties: EmbeddingProperties,
) : ImageSimilarityPort {
    private val log = LoggerFactory.getLogger(javaClass)
    private val store: EmbeddingStore? = properties.dir?.takeIf { it.isNotBlank() }
        ?.let { EmbeddingStore.load(Path.of(it), properties.dim) }

    init {
        if (store == null) log.warn("interior.embedding.dir 이 없어 이미지 유사도 없이 추천합니다")
        else log.info("이미지 임베딩 {}개 로드 ({}차원)", store.size, properties.dim)
    }

    override fun similarities(anchorId: ProductId, candidateIds: List<ProductId>): Map<ProductId, Double> {
        val s = store ?: return emptyMap()
        val anchor = s.rowOf(anchorId) ?: return emptyMap()
        return candidateIds.mapNotNull { id -> s.rowOf(id)?.let { id to s.dot(anchor, it) } }.toMap()
    }

    override fun similaritiesTo(vector: FloatArray, candidateIds: List<ProductId>): Map<ProductId, Double> {
        val s = store ?: return emptyMap()
        if (vector.size != s.dim) {
            log.warn("벡터 차원이 다릅니다 (받은 {}, 상품 임베딩 {}). 이미지 유사도 없이 추천합니다", vector.size, s.dim)
            return emptyMap()
        }
        val norm = kotlin.math.sqrt(vector.sumOf { (it * it).toDouble() }).takeIf { it > 0 } ?: return emptyMap()
        return candidateIds.mapNotNull { id -> s.rowOf(id)?.let { id to s.dotWith(vector, it) / norm } }.toMap()
    }
}

/** 행 우선 float32 벡터 묶음 + 상품 ID → 행 번호 */
class EmbeddingStore(
    private val vectors: FloatArray,
    val dim: Int,
    private val rowById: Map<ProductId, Int>,
) {
    val size: Int get() = rowById.size

    fun rowOf(id: ProductId): Int? = rowById[id]

    private val idByRow: Array<ProductId?> by lazy {
        arrayOfNulls<ProductId>(rowById.size).also { arr -> rowById.forEach { (id, row) -> arr[row] = id } }
    }

    /** row 번째 행의 상품 ID (모든 상품을 훑을 때) */
    fun idAt(row: Int): ProductId = idByRow[row] ?: error("없는 행입니다: $row")

    fun dot(a: Int, b: Int): Double {
        var sum = 0.0
        val offA = a * dim
        val offB = b * dim
        for (i in 0 until dim) sum += vectors[offA + i] * vectors[offB + i]
        return sum
    }

    /** a, b 행의 코사인 (정규화하지 않은 벡터도 길이를 나눠 계산). 길이가 0이면 0 */
    fun cosine(a: Int, b: Int): Double {
        val na = kotlin.math.sqrt(dot(a, a))
        val nb = kotlin.math.sqrt(dot(b, b))
        return if (na == 0.0 || nb == 0.0) 0.0 else dot(a, b) / (na * nb)
    }

    /** 여러 행의 평균 벡터 (회원이 저장한 상품 벡터들의 평균 = 회원 벡터) */
    fun meanOf(rows: List<Int>): FloatArray {
        require(rows.isNotEmpty()) { "평균낼 행이 없습니다" }
        val mean = FloatArray(dim)
        for (row in rows) {
            val off = row * dim
            for (i in 0 until dim) mean[i] += vectors[off + i]
        }
        for (i in 0 until dim) mean[i] /= rows.size.toFloat()
        return mean
    }

    /** row 번째 벡터 복사본 */
    fun vectorAt(row: Int): FloatArray = vectors.copyOfRange(row * dim, row * dim + dim)

    /** 밖에서 온 벡터와 row번째 상품 벡터의 내적 */
    fun dotWith(vector: FloatArray, row: Int): Double {
        var sum = 0.0
        val off = row * dim
        for (i in 0 until dim) sum += vector[i] * vectors[off + i]
        return sum
    }

    companion object {
        /** 이미지 임베딩 (export_backend.py 결과, 이미 정규화됨) */
        fun load(dir: Path, dim: Int): EmbeddingStore = load(dir, dim, "image_emb.f32", "image_emb_ids.txt")

        /**
         * @param normalize true면 행마다 길이를 1로 맞춰 내적이 곧 코사인이 되게 한다
         *  (학습 모델 벡터는 정규화하지 않은 원래 값으로 받는다)
         */
        fun load(dir: Path, dim: Int, vectorsFile: String, idsFile: String, normalize: Boolean = false): EmbeddingStore {
            val ids = Files.readAllLines(dir.resolve(idsFile)).filter { it.isNotBlank() }
            val vectors = FileChannel.open(dir.resolve(vectorsFile), StandardOpenOption.READ).use { ch ->
                val buffer = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size()).order(ByteOrder.LITTLE_ENDIAN)
                FloatArray((ch.size() / 4).toInt()).also { buffer.asFloatBuffer().get(it) }
            }
            require(vectors.size == ids.size * dim) {
                "임베딩 크기가 맞지 않습니다: 벡터 ${vectors.size}개 값, ID ${ids.size}개 × $dim"
            }
            if (normalize) normalizeRows(vectors, dim)
            return EmbeddingStore(vectors, dim, ids.withIndex().associate { (i, id) -> ProductId(id) to i })
        }

        private fun normalizeRows(v: FloatArray, dim: Int) {
            for (row in 0 until v.size / dim) {
                val off = row * dim
                var sq = 0.0
                for (i in 0 until dim) sq += v[off + i] * v[off + i]
                val norm = kotlin.math.sqrt(sq).toFloat()
                if (norm > 0f) for (i in 0 until dim) v[off + i] /= norm
            }
        }
    }
}

@ConfigurationProperties(prefix = "interior.embedding")
data class EmbeddingProperties(
    val dir: String? = null,
    val dim: Int = 512,
)

@Configuration
@EnableConfigurationProperties(EmbeddingProperties::class)
class EmbeddingConfig
