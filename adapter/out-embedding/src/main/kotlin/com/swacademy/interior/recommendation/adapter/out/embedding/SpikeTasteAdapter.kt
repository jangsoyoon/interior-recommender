package com.swacademy.interior.recommendation.adapter.out.embedding

import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.TasteScores
import com.swacademy.interior.recommendation.domain.ProductId
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path

/**
 * 팀원이 SPiKE 학습 결과에서 내보낸 상품 벡터로 회원 취향 점수를 매긴다. 모델(폴더)이 여러 개일 수 있다.
 *
 * 폴더 구성 (팀원 tools/export_embeddings.py 결과의 export/ 폴더)
 *   item_emb.f32    float32 리틀엔디안, 행 우선 (상품 수 × dim), 정규화하지 않은 원래 값
 *   item_ids.txt    n번째 줄 = n번째 행의 item_id
 *   manifest.json   {"modelVersion": "...", "dim": 64, "score": "dot", "normalized": false, ...}
 *   (user_emb.f32, user_ids.txt 는 아마존 사용자 벡터라 서비스에서는 읽지 않는다)
 *
 * 점수는 내적이다. 벡터를 정규화하면 순위가 달라지므로 받은 값 그대로 쓴다 (manifest 의 score 가 dot 이 아니면 그 모델은 건너뜀).
 * 모델끼리 같은 상품이 있으면 먼저 적은 폴더의 모델을 쓴다 (다이닝 v3 · 방 꾸미기 v1 은 겹치는 상품이 없다).
 */
@Component
class SpikeTasteAdapter(
    properties: SpikeProperties,
) : PersonalTastePort {
    private val log = LoggerFactory.getLogger(javaClass)
    private val models: List<Model> = properties.allDirs().mapNotNull(::load)

    private class Model(val version: String, val store: EmbeddingStore)

    private fun load(dir: String): Model? {
        val path = Path.of(dir)
        val manifest = path.resolve("manifest.json")
        if (!Files.exists(manifest)) {
            log.warn("{} 에 manifest.json 이 없어 이 취향 모델은 건너뜁니다", path)
            return null
        }
        val text = Files.readString(manifest)
        val score = stringField(text, "score")
        if (score != null && score != "dot") {
            log.warn("{} 의 score 가 {} 입니다. 내적(dot)만 지원해서 건너뜁니다", path, score)
            return null
        }
        val version = stringField(text, "modelVersion") ?: "spike-unknown"
        val dim = intField(text, "dim") ?: error("manifest.json 에 dim 이 없습니다: $manifest")
        val store = EmbeddingStore.load(path, dim, "item_emb.f32", "item_ids.txt", normalize = false)
        log.info("취향 모델 {} ({}) 상품 벡터 {}개 로드 ({}차원)", version, stringField(text, "dataset"), store.size, dim)
        return Model(version, store)
    }

    init {
        if (models.isEmpty()) log.info("interior.spike.dirs 가 없어 회원 취향 없이 추천합니다")
    }

    override fun isEnabled(): Boolean = models.isNotEmpty()

    override fun tasteScores(likedIds: List<ProductId>, candidateIds: List<ProductId>): TasteScores {
        val scores = mutableMapOf<ProductId, Double>()
        val used = mutableSetOf<String>()
        for (model in models) {
            val store = model.store
            val likedRows = likedIds.mapNotNull(store::rowOf)
            if (likedRows.isEmpty()) continue  // 이 모델 쪽 상품을 저장한 적이 없음
            val member = store.meanOf(likedRows)
            for (id in candidateIds) {
                if (id in scores) continue
                val row = store.rowOf(id) ?: continue
                scores[id] = store.dotWith(member, row)
                used += model.version
            }
        }
        return if (scores.isEmpty()) TasteScores.NONE else TasteScores(scores, used)
    }

    /** 기준 상품이 있는 첫 모델 안에서만 코사인을 매긴다 (모델끼리 벡터는 비교할 수 없다) */
    override fun pairScores(anchorId: ProductId, candidateIds: List<ProductId>): TasteScores {
        for (model in models) {
            val store = model.store
            val anchorRow = store.rowOf(anchorId) ?: continue
            val scores = candidateIds.mapNotNull { id -> store.rowOf(id)?.let { id to store.cosine(anchorRow, it) } }.toMap()
            return if (scores.isEmpty()) TasteScores.NONE else TasteScores(scores, setOf(model.version))
        }
        return TasteScores.NONE
    }

    // manifest 는 몇 개 값만 읽으면 돼서 JSON 라이브러리 없이 꺼낸다
    private fun stringField(json: String, key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1)

    private fun intField(json: String, key: String): Int? =
        Regex("\"$key\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toInt()
}

/**
 * @param dirs 모델 폴더들 (환경 변수에서는 쉼표로 구분: INTERIOR_SPIKE_DIRS=/a,/b)
 * @param dir 예전 설정 이름 (폴더 하나). dirs 앞에 붙인다
 */
@ConfigurationProperties(prefix = "interior.spike")
data class SpikeProperties(
    val dirs: List<String> = emptyList(),
    val dir: String? = null,
) {
    fun allDirs(): List<String> = (listOfNotNull(dir) + dirs).map(String::trim).filter(String::isNotEmpty).distinct()
}

@Configuration
@EnableConfigurationProperties(SpikeProperties::class)
class SpikeConfig
