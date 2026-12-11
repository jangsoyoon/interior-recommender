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
    implementation(project(":adapter:out-llm"))
    implementation(project(":adapter:out-payment"))
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    // 로그인 세션을 Redis에 (Spring Boot 자동 설정, application.yml 의 spring.session). 버전은 Spring Boot BOM이 정한다
    implementation("org.springframework.boot:spring-boot-starter-session-data-redis")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}

springBoot {
    mainClass.set("com.swacademy.interior.InteriorApplicationKt")
}

// bootRun 의 기준 폴더를 저장소 맨 위로: 상대 경로 설정(./data/photos 등)이 실행 방법과 상관없이 같은 곳을 가리키게.
// (기본값은 bootstrap 모듈 폴더라 사진이 bootstrap/data/photos 에 쌓여 워커가 찾지 못했다)
tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    workingDir = rootProject.projectDir
}
