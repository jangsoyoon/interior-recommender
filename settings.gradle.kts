rootProject.name = "interior-recommender"

// 헥사고날 경계를 Gradle 모듈로 강제한다.
// 의존 방향: bootstrap → adapter → application → domain (반대 방향 의존은 컴파일 에러)
include(
    ":core:domain",
    ":core:application",
    ":adapter:in-web",
    ":adapter:out-persistence",
    ":adapter:out-embedding",
    ":adapter:out-storage",
    ":adapter:out-queue",
    ":adapter:out-mail",
    ":adapter:out-security",
    ":adapter:out-oauth",
    ":adapter:out-llm",
    ":adapter:out-payment",
    ":bootstrap",
)
