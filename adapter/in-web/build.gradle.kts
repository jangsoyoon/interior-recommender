// 웹 어댑터: REST 컨트롤러, 요청/응답 DTO, 공통 예외 응답(RFC 7807 ProblemDetail), 보안(로그인·내부 API)
// Spring Boot 4: spring-boot-starter-web → spring-boot-starter-webmvc, Jackson 3(tools.jackson),
//                OAuth2 클라이언트 스타터는 spring-boot-starter-security-oauth2-client
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")
    implementation("tools.jackson.module:jackson-module-kotlin")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
