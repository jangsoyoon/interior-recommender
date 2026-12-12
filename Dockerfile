# interior-api 서버 이미지. compose.yaml 의 api 서비스가 쓴다 (docker compose up --build)
# 1) JDK 로 bootJar 를 만들고  2) JRE 만 있는 이미지에 jar 하나를 올린다

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# 빌드 설정을 먼저 복사해 의존성 받기를 캐시한다 (소스만 바뀌면 이 층은 다시 받지 않음)
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
COPY buildSrc buildSrc
COPY core core
COPY adapter adapter
COPY bootstrap bootstrap
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew :bootstrap:bootJar --no-daemon -q \
 && cp "$(ls bootstrap/build/libs/*.jar | grep -v -- -plain)" /src/app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
