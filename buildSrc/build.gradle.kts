plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
    mavenCentral()
}

// 플러그인 버전은 여기 한 곳에서만 관리한다.
// Kotlin은 Gradle Wrapper에 내장된 Kotlin 버전과 맞춘다 (./gradlew --version의 Kotlin 항목).
//  - 버전이 크게 다르면 buildSrc 클래스패스가 섞이면서 Kotlin 컴파일 작업이 깨질 수 있다.
val kotlinVersion = "2.4.21"
val springBootVersion = "4.0.9"

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-allopen:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-noarg:$kotlinVersion")
    implementation("org.springframework.boot:spring-boot-gradle-plugin:$springBootVersion")
}
