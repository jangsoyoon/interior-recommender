// 비밀번호·인증 코드 해시 어댑터 (BCrypt). 웹 보안 설정과 상관없이 해시만 담당한다
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework:spring-context")
    implementation("org.springframework.security:spring-security-crypto")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
