package com.swacademy.interior

import com.swacademy.interior.recommendation.domain.CompatibilityWeights
import com.swacademy.interior.recommendation.domain.ScoringStrategy
import com.swacademy.interior.recommendation.domain.WeightedCompatibilityScoring
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** 도메인 객체는 Spring을 모르므로, 빈 등록은 실행 모듈에서 한다. */
@Configuration
class RecommendationBeans {
    @Bean
    fun scoringStrategy(): ScoringStrategy = WeightedCompatibilityScoring(CompatibilityWeights())
}
