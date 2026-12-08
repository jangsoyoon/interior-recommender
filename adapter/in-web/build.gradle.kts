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
    // 앱은 쿠키 대신 X-Auth-Token 헤더로 세션을 보낸다 (SessionIdConfig). 세션 저장소(Redis)는 bootstrap 이 붙인다
    implementation("org.springframework.session:spring-session-core")
    // 앱 구글 로그인: ID 토큰(JWT) 서명을 구글 공개키로 확인 (NimbusJwtDecoder)
    implementation("org.springframework.security:spring-security-oauth2-jose")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
