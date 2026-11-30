# interior-recommender

식사 공간 인테리어 어울림 추천 백엔드. 기준 상품(예: 식탁)을 고르면, 품목 연결표에 따라
의자·벤치·매트·수저 등에서 어울리는 상품을 추천 이유와 함께 돌려준다.

## 모듈 구조 (헥사고날)

```
core/domain           추천 규칙. Spring 의존 없음 (어울림 점수, 투톤 비율, 숨은 상품, 정규화)
core/application      port.in(UseCase) / port.out(저장소·외부) / service(UseCase 구현)
adapter/in-web        REST 컨트롤러, DTO, ProblemDetail 에러 응답
adapter/out-persistence  PostgreSQL (상품 카탈로그, 품목 연결표)          ← 2단계
adapter/out-embedding    CLIP 이미지 임베딩 유사도                     ← 2단계
bootstrap             실행 모듈. 어댑터 조립, 설정, 빈 등록
```

의존 방향은 `bootstrap → adapter → application → domain` 하나뿐이고, Gradle 모듈로 나눠서
반대 방향 의존은 컴파일 단계에서 막힌다.

## 규칙

- 도메인에는 `@Component`, `@Service`, `@Transactional` 같은 Spring 의존을 두지 않는다.
  (JPA 어노테이션은 메타데이터로 허용: 2단계에서 도메인 엔티티와 JPA 엔티티를 통합)
- setter 대신 의미 있는 메서드: `colorOverlapRatio()`, `sharesStyleWith()`, `belongsTo()`
- 모든 `application.service`는 `port.in` UseCase를 구현한다.
- `port.out` 저장소는 Spring Data `Repository<T, ID>` 마커만 확장한다 (CrudRepository/JpaRepository 금지).
- 테스트는 UseCase 인터페이스 기준 + Fake 포트로 작성한다.
- 점수 가중치는 `CompatibilityWeights` 한 곳에서 관리하고, 평가(eval_fit_rules.py)로 확인한 뒤에만 바꾼다.

## 실무 프로젝트(heavenly-api)와 비교

| 항목 | heavenly-api | 이 프로젝트 | 이유 |
|---|---|---|---|
| 모듈 | 배포 단위(application/admin/partner) + 공용 library | 헥사고날 계층(domain/application/adapter/bootstrap) | 계층 경계를 컴파일로 강제. 배포 단위가 늘면 bootstrap을 여러 개 둔다 |
| 도메인 위치 | library/domain 안에 엔티티·저장소·서비스·DTO 함께 | domain은 규칙만, 저장소·DTO는 포트와 어댑터로 분리 | 추천 규칙을 Spring·DB 없이 테스트 |
| 의존성 | 모든 하위 모듈에 같은 의존성 일괄 적용 | 모듈마다 필요한 것만, 공통 설정은 buildSrc 컨벤션 플러그인 | 빌드 속도, 경계 유지 |
| 웹 | WebFlux 함수형 라우터 + JPA(블로킹) | Spring MVC + Java 21 가상 스레드 | 블로킹 JPA와 리액티브 혼용 문제를 피함. 라우터/핸들러 분리의 장점은 컨트롤러-UseCase 분리로 유지 |
| 예외 | 도메인별 예외 클래스 다수 + 하나의 ErrorMessageCode enum | 도메인은 sealed 예외, 웹에서 ErrorCode로 변환, RFC 7807 ProblemDetail | 코드 중복 방지(heavenly에는 같은 코드 번호가 여러 개), 표준 응답 형식 |
| 매핑 | ModelMapper + MapStruct(kapt) | Kotlin 확장 함수 | 명시적이고 kapt가 필요 없음 |
| 서비스 | Service 인터페이스 + Impl | UseCase 인터페이스 + Service | 같은 발상, 이름이 사용자 의도를 드러냄 |
| 유지한 것 | 에러 코드 중앙 관리, 로컬 compose, allOpen 설정, 다중 모듈 | 그대로 가져옴 | |

## 실행 준비

1. Gradle Wrapper 복사 (heavenly-api의 것을 그대로 쓰고 버전만 올림)
   ```bash
   cp -r ../../heavenly/heavenly-api/gradle/wrapper gradle/
   cp ../../heavenly/heavenly-api/gradlew ../../heavenly/heavenly-api/gradlew.bat .
   ./gradlew wrapper --gradle-version 8.14
   ```
2. 테스트 (1단계는 DB 없이 도메인·UseCase 테스트만)
   ```bash
   ./gradlew :core:domain:test :core:application:test
   ```
3. 애플리케이션 실행은 2단계(영속성·임베딩 어댑터 구현) 이후. `.env`에 `POSTGRES_PASSWORD`를 넣고 `docker compose up -d`.

## 진행 단계

1. 도메인 + 점수 계산 + UseCase, Fake 포트로 테스트 ← 지금
2. 영속성 어댑터(v2 지식그래프 적재), 임베딩 어댑터
3. 웹 어댑터로 추천 API 연결
4. 사진 분석 API, 작업 큐(Redis Streams), Python 워커
