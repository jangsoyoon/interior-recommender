// 결제 어댑터: 토스페이먼츠 서버 API (결제 승인·취소). 시크릿 키(TOSS_SECRET_KEY)는 서버 환경 변수로만.
// 키가 없으면 결제 승인이 "결제가 아직 준비되지 않았어요"로 거절된다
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
