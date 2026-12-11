// 언어 모델 어댑터: 쇼핑 도우미가 쓰는 Claude Messages API (도구 사용). HTTP 는 Spring RestClient, JSON 은 Jackson 3
// 키(ANTHROPIC_API_KEY)가 없으면 꺼진 상태로 뜬다 (도우미 화면이 "아직 켜져 있지 않아요"를 보여 준다)
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework:spring-web")
    implementation("org.springframework.boot:spring-boot")
    implementation("tools.jackson.module:jackson-module-kotlin")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
