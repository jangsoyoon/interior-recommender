// 이미지 임베딩 어댑터: 미리 계산한 CLIP 벡터(out/backend/image_emb.f32)를 메모리에 올려 유사도를 계산한다
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.apache.commons:commons-csv:1.14.0")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
