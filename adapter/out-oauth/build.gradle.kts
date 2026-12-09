// 간편 로그인 제공자 쪽 호출 (밖으로 나가는 것): 탈퇴·연결 끊기 때 카카오 "연결 끊기" API
// 들어오는 로그인 확인(토큰 검증)은 웹 어댑터(in-web)가 한다
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-web")
    implementation("org.springframework:spring-tx")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
