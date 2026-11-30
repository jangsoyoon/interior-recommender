// Spring을 쓰는 모듈(application, adapter, bootstrap): Spring Boot BOM으로 라이브러리 버전 관리
//
// io.spring.dependency-management 플러그인 대신 Gradle 기본 platform()을 쓴다.
//  - dependency-management 플러그인은 BOM 버전을 모든 configuration에 강제 적용해서,
//    Kotlin 플러그인이 내부적으로 쓰는 Build Tools API(kotlin-build-tools-impl)까지
//    Spring Boot BOM의 Kotlin 버전으로 내려 버린다 → "GRANULARITY is available only since 2.3.0" 에러
//  - platform()은 우리가 선언한 의존성에만 버전을 맞춰 주므로 이 문제가 없다
//
// kotlin-reflect는 Spring이 Kotlin 클래스의 주 생성자를 찾는 데 필요하다.
//  - 없으면 @ConfigurationProperties data class를 생성자가 아닌 setter 방식으로 바인딩하려다 실패한다
plugins {
    id("interior.kotlin")
    id("org.jetbrains.kotlin.plugin.spring")
}

dependencies {
    "implementation"(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    "implementation"("org.jetbrains.kotlin:kotlin-reflect")
}
