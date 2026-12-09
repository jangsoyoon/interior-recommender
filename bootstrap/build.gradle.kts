// 실행 모듈: 모든 어댑터를 조립해서 하나의 애플리케이션으로 띄운다. 설정과 프로필은 여기에만 둔다.
plugins {
    id("interior.spring")
    id("org.springframework.boot")
}

dependencies {
    implementation(project(":core:application"))
    implementation(project(":adapter:in-web"))
    implementation(project(":adapter:out-persistence"))
    implementation(project(":adapter:out-embedding"))
    implementation(project(":adapter:out-storage"))
    implementation(project(":adapter:out-queue"))
    implementation(project(":adapter:out-mail"))
    implementation(project(":adapter:out-security"))
    implementation(project(":adapter:out-oauth"))
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    // 로그인 세션을 Redis에 (Spring Boot 자동 설정, application.yml 의 spring.session). 버전은 Spring Boot BOM이 정한다
    implementation("org.springframework.boot:spring-boot-starter-session-data-redis")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}

springBoot {
    mainClass.set("com.swacademy.interior.InteriorApplicationKt")
}
