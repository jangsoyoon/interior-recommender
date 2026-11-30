// 영속성 어댑터: PostgreSQL 상품 카탈로그와 품목 연결표 (읽기 전용 + 초기 적재)
//
// 카탈로그는 파이썬 파이프라인이 만든 결과를 통째로 적재하고 읽기만 하므로 JDBC로 다룬다.
//  - 수정되는 애그리게잇이 생기면(사진 분석 작업, 노출 로그 등) 그때 JPA 엔티티를 추가한다.
// Spring Boot 4: Flyway는 spring-boot-starter-flyway, Testcontainers는 2.x 모듈 이름
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.apache.commons:commons-csv:1.14.0")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
}
