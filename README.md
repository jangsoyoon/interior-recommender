# interior-api

인테리어 추천 서비스의 백엔드 API. 기준 상품(예: 식탁)을 고르면 품목 연결표에 따라
어울리는 상품을 추천 이유와 함께 돌려주고, 방·추구미 사진을 분석해 가구 세트를 짜 주며,
보드·핀·팔로우, 장바구니·주문·결제, 리뷰, 쇼핑 도우미(Claude)까지 담당한다.

함께 쓰는 저장소 (같은 상위 폴더에 둔다):

| 저장소 | 역할 |
|---|---|
| `interior-api` (이 저장소) | Spring Boot API 서버 |
| `interior-data` | 상품 카탈로그·CLIP 임베딩 파이프라인, 사진 분석 워커(`room_worker.py`) |
| `interior-web` | Next.js 웹 |

## 모듈 구조 (헥사고날)

```
core/domain               도메인 규칙. Spring 의존 없음
                          (recommendation, analysis, board, member, shopping, curation, guide, assistant)
core/application          port.in(UseCase) / port.out(저장소·외부) / service(UseCase 구현)
adapter/in-web            REST 컨트롤러, DTO, ProblemDetail 에러 응답, 로그인·세션·내부 API 보안
adapter/out-persistence   PostgreSQL (JDBC 카탈로그 + JPA), Flyway 마이그레이션
adapter/out-embedding     미리 계산한 CLIP 이미지 벡터로 유사도 계산
adapter/out-storage       업로드 사진 저장 (EXIF 제거, WebP 읽기)
adapter/out-queue         사진 분석 작업 큐 (Redis Streams, 파이썬 워커가 소비)
adapter/out-mail          이메일 인증 코드 발송 (SMTP 없으면 로그로 출력)
adapter/out-security      비밀번호·인증 코드 해시 (BCrypt)
adapter/out-oauth         간편 로그인 제공자 호출 (카카오 연결 끊기)
adapter/out-llm           쇼핑 도우미용 Claude Messages API (도구 사용)
adapter/out-payment       토스페이먼츠 결제 승인·취소
bootstrap                 실행 모듈. 어댑터 조립, 설정, 빈 등록
```

의존 방향은 `bootstrap → adapter → application → domain` 하나뿐이고, Gradle 모듈로 나눠서
반대 방향 의존은 컴파일 단계에서 막힌다. 공통 빌드 설정은 `buildSrc`의 컨벤션 플러그인(`interior.*`)에 있다.

기술 스택: Kotlin 2.4, Java 21(가상 스레드), Spring Boot 4 (Spring MVC, Jackson 3), PostgreSQL 16(pgvector 이미지),
Redis 7, Flyway, Gradle 9.

## 주요 API

모두 `/api/v1` 아래에 있다. 워커·내보내기 스크립트 전용은 `/internal` (`INTERIOR_INTERNAL_TOKEN` 필요).

| 영역 | 경로 |
|---|---|
| 상품·추천 | `/products`, `/products/{itemId}/similar`, `/recommendations`, `/products/trending`, `/homes`(첫 화면) |
| 사진 분석 | `/room-analyses` (방·추구미 사진 업로드, 결과, 세트, 비슷한 가구) |
| 보드·핀 | `/me/boards`, `/boards`(공개 보드), `/pins`, `/me/following/boards`, `/me/saved-photos` |
| 내 공간 | `/me/spaces`, `/me/taste/compare` |
| 회원·로그인 | `/auth`(이메일·카카오·구글), `/auth/web`, `/me`, `/me/login-methods`, `/members`, `/me/follows` |
| 쇼핑 | `/me/cart`, `/me/orders`(토스 결제 승인·취소), `/me/bookmarks`, `/brands` |
| 리뷰 | `/products/{itemId}/reviews`, `/me/product-reviews`, `/me/reviews`, `/reviewers`, `/me/reviewer-taste` |
| 큐레이션 | `/looks` |
| 쇼핑 도우미 | `/assistant/chat`, `/me/assistant/conversations` |

## 규칙

- 도메인에는 `@Component`, `@Service`, `@Transactional` 같은 Spring 의존을 두지 않는다.
  (JPA 어노테이션은 메타데이터로 허용: 도메인 엔티티를 JPA 엔티티로 그대로 매핑)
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

## 실행

### 준비

1. JDK 21, Docker
2. `.env.example`을 `.env`로 복사하고 값을 채운다 (`.env`는 커밋하지 않는다)
   - 필수: `POSTGRES_PASSWORD`, `DB_PASSWORD` (같은 값)
   - 카탈로그: `INTERIOR_SEED_DIR`, `INTERIOR_EMBEDDING_DIR` (interior-data 파이프라인 결과 폴더)
   - 선택: `ANTHROPIC_API_KEY`(쇼핑 도우미), `TOSS_SECRET_KEY`(결제), `INTERIOR_KAKAO_*`·`INTERIOR_GOOGLE_CLIENT_IDS`(간편 로그인),
     `INTERIOR_MAIL_*`(SMTP), `INTERIOR_INTERNAL_TOKEN`(워커용 내부 API)
   - 선택 값이 비어 있으면 해당 기능만 꺼진 상태로 뜬다. 전체 목록은 `bootstrap/src/main/resources/application.yml`

### 팀원 셋업 (처음 받을 때)

git에는 코드와 DB 스키마(Flyway)만 있다. **데이터는 git에 없으니** 아래 세 파일을 따로 받는다 (공유 드라이브 등).

| 파일 | 내용 | 놓는 곳 |
|---|---|---|
| `interior-db.dump` | DB 전체 (상품·회원·보드·주문·리뷰…). 회원 데이터가 들어 있으니 외부 공유·커밋 금지 | 어디든 (복원에만 씀) |
| `interior-data-out.tar.gz` | 상품 CSV, CLIP 임베딩, 리뷰어·데모 계정, 취향 모델 | `interior-data/` 안에서 풀기 → `interior-data/out/...` |
| `photos.tar.gz` | 업로드된 사진 | `interior-api/` 안에서 풀기 → `interior-api/data/photos` |

```bash
# 1) 세 저장소를 같은 상위 폴더에 받는다
git clone https://github.com/jangsoyoon/interior-api.git
git clone https://github.com/jangsoyoon/interior-data.git
git clone https://github.com/jangsoyoon/interior-web.git

# 2) 데이터 파일 풀기
tar xzf interior-data-out.tar.gz -C interior-data
tar xzf photos.tar.gz -C interior-api

# 3) .env 만들기: 비밀번호는 아무 값이나 (POSTGRES_PASSWORD 와 DB_PASSWORD 를 같게),
#    INTERIOR_SEED_DIR 등 경로는 .env.example 의 예시처럼 내 컴퓨터 절대경로로
cd interior-api
cp .env.example .env

# 4) DB를 띄우고 덤프를 복원한다 (서버를 켜기 전에. 스키마·Flyway 기록까지 덤프에 들어 있다)
docker compose up -d postgres
docker compose exec -T postgres pg_restore -U interior -d interior --no-owner < /경로/interior-db.dump

# 5) 실행
./scripts/dev.sh --no-worker   # 워커는 interior-data/.venv 를 만든 뒤에
```

- API 키(`ANTHROPIC_API_KEY`, `TOSS_SECRET_KEY`, 카카오·구글·메일)는 git으로 주고받지 않는다. 비워 두면 그 기능만 꺼진다.
- 처음부터 다시 하려면 `docker compose down -v`(DB 볼륨 삭제) 후 4)부터.
- 5433·6380 포트를 다른 컨테이너가 쓰고 있으면 `docker compose up`이 실패한다 (`docker ps`로 확인).
- 덤프 만들기 (데이터를 주는 쪽): `docker compose exec -T postgres pg_dump -U interior -d interior -Fc > interior-db.dump`

### 한 번에 띄우기

```bash
./scripts/dev.sh              # DB·Redis → 서버(:8080) → 사진 분석 워커 → 웹(:3000)
./scripts/dev.sh --no-web     # 웹 없이
./scripts/dev.sh --no-worker  # 워커 없이
./scripts/dev.sh --qwen       # 워커를 로컬 Qwen 으로 (Claude API 키 없이)
```

서버는 `devlogin` 프로필로 뜨고 로그는 `bootrun.log`에 남는다. Ctrl+C 한 번이면 모두 꺼지고,
DB·Redis 컨테이너는 `docker compose stop`으로 따로 끈다.

### 따로 띄우기

```bash
docker compose up -d                  # PostgreSQL :5433, Redis :6380
set -a; . ./.env; set +a
./gradlew :bootstrap:bootRun
```

DB 스키마는 서버가 뜰 때 Flyway가 맞춘다 (`adapter/out-persistence/src/main/resources/db/migration`).

### 테스트

```bash
./gradlew :core:domain:test :core:application:test   # DB 없이 (도메인 + UseCase, Fake 포트)
./gradlew test                                       # 전체 (영속성 테스트는 Testcontainers라 Docker 필요)
```
