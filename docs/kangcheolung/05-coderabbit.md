# CodeRabbit 자동 리뷰 설정 (이슈 #5 · PR #6)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-11-23, `develop` |
| 브랜치 | `chore/5-coderabbit` |
| 커밋 | `ed1df0a` |
| 변경 | `.coderabbit.yaml` 1개, +50 |

## 배경

PR 이 열릴 때 자동 리뷰를 받아, 사람이 보기 전에 놓치기 쉬운 문제를 먼저 거르려고 했다.

## 구현 내용

DocGrid 의 설정을 가져오고, 레포 구조 차이(`backend/` 폴더가 없음)에 맞춰 경로 두 곳만 바꿨다.

### 주요 설정

| 설정 | 값 |
|---|---|
| 언어 | 한국어 |
| 리뷰 성향 | `chill` |
| 자동 리뷰 | 켬, draft PR 은 제외 |
| 요약, 시퀀스 다이어그램 | 켬 |

### 경로별 검토 지침

| 경로 | 보는 것 |
|---|---|
| `src/main/java/**/*.java` | SOLID, 스프링 어노테이션, 의존성 주입, 예외 처리 |
| `src/test/**/*.java` | 커버리지, 테스트 어노테이션, mock, 이름 |
| `**/*.{yml,yaml,properties}` | 보안, DB, 환경 설정 |
| `**/dto/**/*.java` | 검증 누락, 불변성(record 등), 필드 이름 |
| `**/{domain,entity,entities}/**/*.java` | LAZY 로딩, 롬복 순환 참조 |

리뷰에서 빼는 것: `build/`, `.gradle/`, `gradle/wrapper/`, `gradlew*`, `out/`, `node_modules/`, `.class`·`.jar`·`.war`.

## API 변경

없음.

## 설계 결정

- **DocGrid 설정을 그대로 가져왔다.** 팀이 이미 쓰던 기준이라 새로 정할 이유가 없었다.
- 마이그레이션 검증 지침은 원본에 없어 추가하지 않았다.

## 검증

| 확인 | 결과 |
|---|---|
| YAML 파싱 | 성공, `path_instructions` 5개, `path_filters` 9개 |
| `./gradlew cleanTest build` | 성공 |

## 운영하면서 알게 된 것

- ~~CodeRabbit 앱을 조직에 설치해야 한다~~ 해결됨 (이후 PR 에서 리뷰가 달림)
- 실제로 고친 지적: [16-cd-image.md](16-cd-image.md) 의 동시 실행 문제 2건, [23-nginx-https.md](23-nginx-https.md) 의 헤더 위조 문제
- **새 커밋을 올려도 다시 리뷰하지 않을 때가 있다** (검사 상태가 `skipping`). 다시 보려면 PR 에 `@coderabbitai review` 댓글을 단다.
- 코드 변경이 외부 서비스로 전송된다. 레포가 public 이고 비밀 값을 올리지 않는 것이 전제다.

## 남은 이슈

- 마이그레이션(`**/db/migration/**`) 검토 지침 추가 (#25 로 마이그레이션이 생겼다)
- 도메인 구조에 맞춘 `path_instructions` 조정

closes #5
