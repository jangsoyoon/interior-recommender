package com.swacademy.interior.recommendation.adapter.out.persistence

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration

/**
 * 영속성 어댑터 설정.
 * 상품 카탈로그는 파이썬 파이프라인 결과(out/backend/)를 적재해서 읽기만 하므로 JDBC로 다룬다.
 */
@Configuration
@EnableConfigurationProperties(SeedProperties::class)
class PersistenceConfig

/**
 * 초기 적재 설정.
 * interior.seed.dir 에 products.csv, complements.csv 가 있는 폴더를 주면 시작할 때 적재한다 (여러 번 실행해도 결과가 같다).
 */
@ConfigurationProperties(prefix = "interior.seed")
data class SeedProperties(
    val dir: String? = null,
)
