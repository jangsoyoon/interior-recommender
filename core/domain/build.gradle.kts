// 도메인: 추천 규칙과 공간 분석 작업의 상태 규칙만 담는다.
// Spring 런타임(@Component, @Transactional 등)에는 의존하지 않는다.
// 상태가 바뀌는 애그리게잇(RoomAnalysis)은 도메인 엔티티와 JPA 엔티티를 통합하므로
// jakarta.persistence / Hibernate 어노테이션을 메타데이터로만 쓴다 (compileOnly: 도메인 테스트에는 불필요).
plugins {
    id("interior.kotlin")
    id("interior.jpa")
}

dependencies {
    compileOnly(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    compileOnly("jakarta.persistence:jakarta.persistence-api")
    compileOnly("org.hibernate.orm:hibernate-core")
}
