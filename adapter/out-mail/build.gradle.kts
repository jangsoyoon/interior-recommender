// 메일 어댑터: 이메일 인증 코드 발송 (SMTP, Spring Mail). SMTP 설정이 없으면 서버 로그에 코드를 찍는다 (로컬 개발용)
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot-starter-mail")
    // 코드 저장(트랜잭션)이 끝난 뒤에 메일을 보내려고 (TransactionSynchronization)
    implementation("org.springframework:spring-tx")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
