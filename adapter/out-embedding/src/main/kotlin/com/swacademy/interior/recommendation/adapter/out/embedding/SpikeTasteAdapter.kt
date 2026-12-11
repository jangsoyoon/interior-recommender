package com.swacademy.interior.recommendation.adapter.out.embedding

import com.swacademy.interior.recommendation.application.port.out.PersonalTastePort
import com.swacademy.interior.recommendation.application.port.out.ReviewerScores
import com.swacademy.interior.recommendation.application.port.out.ReviewerTastePort
import com.swacademy.interior.recommendation.application.port.out.TasteScores
import com.swacademy.interior.recommendation.domain.PairModelKind
import com.swacademy.interior.recommendation.domain.ProductId
import com.swacademy.interior.recommendation.domain.ReviewerModel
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
 *
 * 텍스트 투영 모델 (interior.spike.text-dirs): 상품 프로필 글을 학습된 텍스트 투영망으로 바꾼 벡터 (길이 1, score "cosine").
 *   구매 기록이 없는 새 상품도 사진 + 태그로 쓴 글을 투영하면 벡터가 생긴다 (interior-data 의 photo_profiles_v1.py → project_text.py).
 *   기준 상품 어울림(pairScores)에만 쓴다. 학습 벡터와 같은 공간이 아니라 한 비교 안에서 섞지 않는다.
 *   평가 (다이닝 20과제, 2026-12-06): 학습 때 본 상품 +0.036, 처음 보는 상품 +0.025 (둘 다 서비스만 대비, 사진 글 3회 평균)
 */
@Component
class SpikeTasteAdapter(
    properties: SpikeProperties,
) : PersonalTastePort, ReviewerTastePort {
    private val log = LoggerFactory.getLogger(javaClass)
    private val models: List<Model> =
        properties.allDirs().mapNotNull { load(it, Kind.LEARNED) } +
            properties.allTextDirs().mapNotNull { load(it, Kind.TEXT) }

    /** LEARNED: 구매 기록으로 학습한 상품 벡터 (내적). TEXT: 프로필 글의 텍스트 투영 벡터 (길이 1, 코사인) */
    private enum class Kind(val score: String) { LEARNED("dot"), TEXT("cosine") }

    /** users: 학습 데이터 리뷰어의 사용자 벡터 (user_emb.f32 가 있는 학습 모델만). "리뷰어로 체험하기"에 쓴다 */
    private class Model(val version: String, val store: EmbeddingStore, val kind: Kind, val users: EmbeddingStore? = null, val dataset: String = "")

    private fun load(dir: String, kind: Kind): Model? {
        val path = Path.of(dir)
        val manifest = path.resolve("manifest.json")
        if (!Files.exists(manifest)) {
            log.warn("{} 에 manifest.json 이 없어 이 모델은 건너뜁니다", path)
            return null
        }
        val text = Files.readString(manifest)
        val score = stringField(text, "score")
        if (score != null && score != kind.score) {
            log.warn("{} 의 score 가 {} 입니다. 이 설정({})은 {} 만 받아서 건너뜁니다", path, score, kind, kind.score)
            return null
        }
        val baseVersion = stringField(text, "modelVersion") ?: "spike-unknown"
        val dim = intField(text, "dim") ?: error("manifest.json 에 dim 이 없습니다: $manifest")
        val store = when (kind) {
            Kind.LEARNED -> EmbeddingStore.load(path, dim, "item_emb.f32", "item_ids.txt", normalize = false)
            // 파일 이름은 manifest 의 items.vectors / items.ids (없으면 팀원 export 기본 이름)
            Kind.TEXT -> EmbeddingStore.load(
                path, dim,
                stringField(text, "vectors") ?: "item_text_emb.f32",
                stringField(text, "ids") ?: "item_ids.txt",
                normalize = true,
            )
        }
        // 텍스트 투영은 같은 학습에서 나왔어도 다른 벡터라 버전을 나눠 기록한다
        val version = if (kind == Kind.TEXT) "$baseVersion-text" else baseVersion
        log.info("SPiKE {} 모델 {} ({}) 상품 벡터 {}개 로드 ({}차원)", kind, version, stringField(text, "dataset"), store.size, dim)
        // 사용자 벡터: 아마존 리뷰어 ID → 행 (상품 ID 자리에 리뷰어 ID를 넣어 같은 저장소 형식으로 읽는다)
        val users = if (kind == Kind.LEARNED && Files.exists(path.resolve("user_emb.f32")) && Files.exists(path.resolve("user_ids.txt"))) {
            EmbeddingStore.load(path, dim, "user_emb.f32", "user_ids.txt", normalize = false)
                .also { log.info("SPiKE 모델 {} 사용자 벡터 {}개 로드 (리뷰어로 체험하기)", version, it.size) }
        } else null
        return Model(version, store, kind, users, stringField(text, "dataset").orEmpty())
    }

    init {
        if (models.isEmpty()) log.info("interior.spike.dirs 가 없어 회원 취향 없이 추천합니다")
    }

    override fun isEnabled(): Boolean = models.isNotEmpty()

    override fun tasteScores(likedIds: List<ProductId>, candidateIds: List<ProductId>): TasteScores {
        val scores = mutableMapOf<ProductId, Double>()
        val used = mutableSetOf<String>()
        // 취향은 학습 벡터로만 본다 (텍스트 투영으로 만든 회원 벡터는 평가한 적이 없다)
        for (model in models.filter { it.kind == Kind.LEARNED }) {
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

    /**
     * 기준 상품이 있는 모델 하나 안에서만 코사인을 매긴다 (모델끼리, 학습 벡터와 텍스트 투영 벡터끼리는 비교할 수 없다).
     * 고르는 순서:
     *  1. 학습 모델 중 기준 상품이 있고 후보의 MIN_COVERAGE 이상을 덮는 것 (평가로 가장 확실한 쪽)
     *  2. 텍스트 투영 모델 중 기준 상품이 있고 MIN_COVERAGE 이상을 덮는 것 (새 상품이 많은 카탈로그)
     *  3. 둘 다 없으면 후보를 가장 많이 덮는 모델 (빈 후보는 서비스가 중립값으로 채운다)
     * 덮는 비율을 보는 이유: 벡터 없는 후보가 많으면 중립값이 너무 많아져 효과가 묻힌다
     * (방 사진 평가에서 침실 후보의 74%가 벡터가 없어 중립 처리됐다).
     */
    override fun pairScores(anchorId: ProductId, candidateIds: List<ProductId>): TasteScores {
        val results = models.mapNotNull { model ->
            val store = model.store
            val anchorRow = store.rowOf(anchorId) ?: return@mapNotNull null
            val scores = candidateIds.mapNotNull { id -> store.rowOf(id)?.let { id to store.cosine(anchorRow, it) } }.toMap()
            if (scores.isEmpty()) null else model to scores
        }
        if (results.isEmpty()) return TasteScores.NONE
        val enough = candidateIds.size * MIN_COVERAGE
        val (model, scores) = results.firstOrNull { (m, s) -> m.kind == Kind.LEARNED && s.size >= enough }
            ?: results.firstOrNull { (m, s) -> m.kind == Kind.TEXT && s.size >= enough }
            ?: results.maxBy { it.second.size }
        val pairKind = if (model.kind == Kind.TEXT) PairModelKind.TEXT else PairModelKind.LEARNED
        return TasteScores(scores, setOf(model.version), pairKind)
    }

    /**
     * 리뷰어가 있는 학습 모델 하나에서, 그 사람의 사용자 벡터로 모델의 모든 상품을 매긴다 (모델 점수 그대로 = 내적).
     * 팀원 sample_scores.csv 와 같은 계산이다
     */
    override fun topFor(model: ReviewerModel, reviewerId: String, limit: Int, exclude: Set<ProductId>): ReviewerScores {
        val key = ProductId(reviewerId)
        val found = modelWithUser(model, key) ?: return ReviewerScores.NONE
        return scoreAll(found, key, limit, exclude)
    }

    /** 사용자 벡터끼리 코사인 (취향이 비슷한 리뷰어). 5만 명 × 64차원이라 매번 전부 훑어도 수십 ms */
    override fun similarReviewers(model: ReviewerModel, reviewerId: String, limit: Int): List<Pair<String, Double>> {
        val key = ProductId(reviewerId)
        val found = modelWithUser(model, key) ?: return emptyList()
        val users = found.users!!
        val me = users.rowOf(key)!!
        return (0 until users.size).asSequence()
            .filter { it != me }
            .map { row -> users.idAt(row).value to users.cosine(me, row) }
            .sortedByDescending { it.second }
            .take(limit)
            .toList()
    }

    /** 학습된 사용자 벡터 · 후보 상품 벡터 (그 사용자가 있는 모델 안의 후보만) */
    override fun userScores(model: ReviewerModel, userId: String, candidateIds: List<ProductId>): TasteScores {
        val key = ProductId(userId)
        val found = modelWithUser(model, key) ?: return TasteScores.NONE
        val vector = found.users!!.vectorAt(found.users.rowOf(key)!!)
        val scores = candidateIds.mapNotNull { id -> found.store.rowOf(id)?.let { id to found.store.dotWith(vector, it) } }.toMap()
        return if (scores.isEmpty()) TasteScores.NONE else TasteScores(scores, setOf(found.version))
    }

    /** manifest 의 dataset 이름(interior_dining_v3, interior_room_v4b_mu3…)으로 다이닝·방 모델을 가른다 */
    private fun modelWithUser(model: ReviewerModel, key: ProductId): Model? =
        models.firstOrNull { m -> m.users?.rowOf(key) != null && m.dataset.contains(model.name.lowercase()) }

    private fun scoreAll(model: Model, key: ProductId, limit: Int, exclude: Set<ProductId>): ReviewerScores {
        val users = model.users!!
        val userRow = users.rowOf(key)!!
        val vector = users.vectorAt(userRow)
        val store = model.store
        val scored = (0 until store.size).asSequence()
            .map { row -> store.idAt(row) to row }
            .filter { (id, _) -> id !in exclude }
            .map { (id, row) -> id to store.dotWith(vector, row) }
            .sortedByDescending { it.second }
            .take(limit)
            .toList()
        return ReviewerScores(scored, model.version)
    }

    // manifest 는 몇 개 값만 읽으면 돼서 JSON 라이브러리 없이 꺼낸다
    private fun stringField(json: String, key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1)

    private fun intField(json: String, key: String): Int? =
        Regex("\"$key\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toInt()

    companion object {
        /** 후보 중 이 비율 이상에 벡터가 있어야 그 모델을 어울림에 우선 쓴다 */
        const val MIN_COVERAGE = 0.5
    }
}

/**
 * @param dirs 모델 폴더들 (환경 변수에서는 쉼표로 구분: INTERIOR_SPIKE_DIRS=/a,/b)
 * @param dir 예전 설정 이름 (폴더 하나). dirs 앞에 붙인다
 * @param textDirs 텍스트 투영 벡터 폴더들 (manifest score "cosine"). 기준 상품 어울림에만 쓴다
 */
@ConfigurationProperties(prefix = "interior.spike")
data class SpikeProperties(
    val dirs: List<String> = emptyList(),
    val dir: String? = null,
    val textDirs: List<String> = emptyList(),
) {
    fun allDirs(): List<String> = (listOfNotNull(dir) + dirs).cleaned()

    fun allTextDirs(): List<String> = textDirs.cleaned()

    private fun List<String>.cleaned() = map(String::trim).filter(String::isNotEmpty).distinct()
}

@Configuration
@EnableConfigurationProperties(SpikeProperties::class)
class SpikeConfig
