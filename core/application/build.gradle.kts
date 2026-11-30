// 애플리케이션: UseCase(port.in), 외부 의존 추상화(port.out), UseCase 구현(service)
plugins {
    id("interior.spring")
}

dependencies {
    api(project(":core:domain"))
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-tx")
    // port.out 저장소는 Spring Data의 Repository 마커 인터페이스를 확장한다 (Fake 구현 부담 최소화)
    api("org.springframework.data:spring-data-commons")
}
