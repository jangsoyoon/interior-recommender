// 작업 큐 어댑터: Redis Streams. 파이썬 워커가 같은 스트림을 소비 그룹으로 읽는다
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
}
