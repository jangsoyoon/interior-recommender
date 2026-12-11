// 영속성 어댑터: PostgreSQL
//  - 상품 카탈로그(읽기 전용): JDBC. 파이썬 파이프라인 결과를 적재하고 읽기만 한다
//  - 공간 분석 작업(상태가 바뀜): JPA. 도메인 엔티티(RoomAnalysis)를 그대로 매핑하고,
//    application.port.out 의 RoomAnalysisRepository를 Spring Data가 직접 구현한다
// Spring Boot 4: Flyway는 spring-boot-starter-flyway, Testcontainers는 2.x 모듈 이름
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.apache.commons:commons-csv:1.14.0")
    // 상품 리뷰 41만 개를 COPY 로 빠르게 적재하려고 드라이버 API(PGConnection)를 직접 쓴다
    implementation("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
}
