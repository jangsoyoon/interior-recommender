package com.swacademy.interior

import com.swacademy.interior.recommendation.domain.CompatibilityWeights
import com.swacademy.interior.recommendation.domain.ScoringStrategy
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** 도메인 객체는 Spring을 모르므로, 빈 등록은 실행 모듈에서 한다. */
@Configuration
@EnableConfigurationProperties(ScoringProperties::class)
class RecommendationBeans {
    @Bean
    fun scoringStrategy(properties: ScoringProperties): ScoringStrategy {
        val defaults = CompatibilityWeights()
        val weights = defaults.copy(
            pairModel = properties.pairModel ?: defaults.pairModel,
            pairModelText = properties.pairModelText ?: defaults.pairModelText,
            pairModelScopes = properties.pairModelScopes ?: defaults.pairModelScopes,
            pieceTagScale = properties.pieceTagScale ?: defaults.pieceTagScale,
            currentRoomFit = properties.currentRoomFit ?: defaults.currentRoomFit,
        )
        // 가중치를 바꿨는데 버전을 안 바꾸면 행동 기록에서 두 설정이 섞인다 → 기본값과 다르면 버전에 표시
        val version = properties.version?.takeIf { it.isNotBlank() }
            ?: if (weights == defaults) WeightedCompatibilityScoring.VERSION else "${WeightedCompatibilityScoring.VERSION}-custom"
        return WeightedCompatibilityScoring(weights, version)
    }
}

/**
 * 평가 결과에 따라 자주 바꿔 볼 가중치만 설정으로 뺀다. 비워 두면 CompatibilityWeights 기본값.
 * @param pairModel 다이닝 상품 → 상품의 학습 모델(SPiKE) 어울림 비중 (리뷰로 학습한 벡터). 0이면 끈다
 * @param pairModelText 같은 어울림을 사진 글 투영 벡터로 매길 때의 비중
 * @param pairModelScopes 학습 모델 어울림을 쓰는 품목 묶음
 * @param pieceTagScale "+ 비슷한 상품"에서 색·마감·소재에 곱하는 배수
 * @param currentRoomFit 원하는 스타일 사진의 + 목록에서 지금 공간 가구와의 어울림 배수. 0이면 끈다
 * @param version 점수 규칙 버전 이름. 비우면 기본 버전 (기본값과 다른 가중치면 -custom 이 붙는다)
 */
@ConfigurationProperties(prefix = "interior.scoring")
data class ScoringProperties(
    val pairModel: Double? = null,
    val pairModelText: Double? = null,
    val pairModelScopes: Set<String>? = null,
    val pieceTagScale: Double? = null,
    val currentRoomFit: Double? = null,
    val version: String? = null,
)
