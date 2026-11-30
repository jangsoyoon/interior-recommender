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
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}

springBoot {
    mainClass.set("com.swacademy.interior.InteriorApplicationKt")
}
