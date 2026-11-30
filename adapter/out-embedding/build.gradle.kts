// 이미지 임베딩 어댑터: 미리 계산한 CLIP 벡터를 읽어 유사도 계산. 2단계에서 구현
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
}
