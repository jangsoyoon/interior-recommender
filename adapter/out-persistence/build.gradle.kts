// 영속성 어댑터: PostgreSQL (상품 카탈로그, 품목 연결표). 2단계에서 구현
// Spring Boot 4는 Testcontainers 2.x를 쓴다 (모듈 이름 앞에 testcontainers- 가 붙음)
plugins {
    id("interior.spring")
    id("interior.jpa")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
}
