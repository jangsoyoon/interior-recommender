package com.swacademy.interior.recommendation.adapter.out.persistence

import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.context.annotation.Configuration
import org.springframework.data.jpa.repository.config.EnableJpaRepositories

/**
 * JPA는 상태가 바뀌는 애그리게잇에만 쓴다: 공간 분석 작업, 회원, 보드, 장바구니·북마크.
 * - 저장소: application.port.out 의 저장소 인터페이스를 Spring Data가 직접 구현한다
 * - 범위를 이 패키지들로 한정하는 이유: 추천 쪽 ProductRepository 등도 Repository 마커를 확장하지만
 *   엔티티가 아니라 JDBC로 구현하므로, Spring Data가 건드리면 안 된다
 */
@Configuration
@EnableJpaRepositories(
    basePackages = [
        "com.swacademy.interior.analysis.application.port.out",
        "com.swacademy.interior.member.application.port.out",
        "com.swacademy.interior.board.application.port.out",
        "com.swacademy.interior.shopping.application.port.out",
        "com.swacademy.interior.curation.application.port.out",
        "com.swacademy.interior.assistant.application.port.out",
    ]
)
@EntityScan(
    basePackages = [
        "com.swacademy.interior.analysis.domain",
        "com.swacademy.interior.member.domain",
        "com.swacademy.interior.board.domain",
        "com.swacademy.interior.shopping.domain",
        "com.swacademy.interior.curation.domain",
        "com.swacademy.interior.assistant.domain",
    ]
)
class AnalysisJpaConfig
