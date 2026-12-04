// 사진 저장 어댑터: 업로드 사진을 로컬 폴더에 저장한다 (워커가 같은 폴더를 읽음). 나중에 객체 저장소로 교체
// 저장 전에 사진을 다시 그려서 EXIF(촬영 위치·기기·시각)를 지운다
//  - metadata-extractor: 지우기 전에 회전 정보(Orientation)를 읽어 사진을 바로 세우기 위해
//  - TwelveMonkeys imageio-webp: 핀터레스트 등에서 받은 WebP 사진을 ImageIO로 읽기 위해
plugins {
    id("interior.spring")
}

dependencies {
    implementation(project(":core:application"))
    implementation("org.springframework.boot:spring-boot")
    implementation("com.drewnoakes:metadata-extractor:2.19.0")
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.12.0")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
