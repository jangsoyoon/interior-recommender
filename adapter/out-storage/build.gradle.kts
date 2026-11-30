// 사진 저장 어댑터: 업로드 사진을 로컬 폴더에 저장한다 (워커가 같은 폴더를 읽음). 나중에 객체 저장소로 교체
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot")
}
