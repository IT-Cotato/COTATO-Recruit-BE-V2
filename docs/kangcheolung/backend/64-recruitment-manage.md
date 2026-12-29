# 모집 공고 수정·삭제·조기 마감·다시 모집 API (이슈 #64 · PR #65)

| 항목 | 내용 |
|---|---|
| 작성 | 2026-12-29 |
| 브랜치 | `feat/64-recruitment-manage` → `develop` |
| 커밋 | `2ecfa19` (기능), `2d74461` (테스트) |
| 명세 | 5.2.1.2 조기 마감·다시 모집, 5.2.1.4 공고 수정, 5.2.1.5 공고 삭제 |
| 변경 | `PUT`·`DELETE /api/admin/recruitments/{recruitmentId}`, `POST .../close`, `POST .../reopen`, 에러 코드 `RECRUITMENT-004`·`005` |

## 배경

등록([60](60-recruitment-create.md))과 조회([62](62-recruitment-query.md))까지는 저장한 공고를 바꿀 방법이 없었다.
임시저장한 공고를 이어 써서 공개하고, 일정을 고치고, 모집을 일찍 닫거나 다시 여는 API 를 더했다. 마이그레이션은 추가하지 않았다.

## 구현 내용

### 요청이 지나가는 순서

```text
AdminRecruitmentController   요청 받기
RecruitmentService           운영진 권한 확인 → 공고를 잠그고 읽기 → (수정만) version 비교
Recruitment                  지금 상태에서 되는 작업인지 확인하고 반영
RecruitmentQueryService      바뀐 상세를 다시 읽어 응답 (삭제는 제외)
```

| 클래스 | 역할 |
|---|---|
| `api/admin/recruitment/controller/AdminRecruitmentController` | 엔드포인트 4개와 Swagger 설명 |
| `api/admin/recruitment/dto/UpdateRecruitmentRequest` | 수정 요청. 등록 값 + `version` |
| `api/admin/recruitment/dto/RecruitmentDetailResponse` | `version` 추가 |
| `domain/recruitment/service/RecruitmentService` | `update`, `closeEarly`, `reopen`, `delete` |
| `domain/recruitment/entity/Recruitment` | 바꿀 수 있는지 판단하는 규칙 |
| `domain/recruitment/entity/RecruitmentDetails` | 마감이 현재 이후인지 검사할지 고를 수 있게 함 |
| `domain/recruitment/repository/RecruitmentRepository` | `findForUpdate` (행 잠금) |

함께 고친 설정:

| 파일 | 내용 |
|---|---|
| `SecurityConfig` | 새 메서드·경로는 로그인 필요 |
| `CorsConfig` | 로컬 HTTPS 프론트에서 `PUT`·`DELETE`, `close`·`reopen` 의 `POST` 허용 |
| `AuthOpenApi` | `close`·`reopen` 경로에 Bearer 인증 표시 |

## API 명세

권한: 이용 중(ACTIVE)인 ADMIN·MASTER. 네 API 모두 `X-CSRF-TOKEN` 헤더가 필요하다.

| 호출 | 요청 본문 | 응답 `data` |
|---|---|---|
| `PUT /api/admin/recruitments/{recruitmentId}` | 등록 요청의 값 + `version` | 수정한 상세 |
| `DELETE /api/admin/recruitments/{recruitmentId}` | 없음 | 없음 |
| `POST /api/admin/recruitments/{recruitmentId}/close` | 없음 | 바뀐 상세 |
| `POST /api/admin/recruitments/{recruitmentId}/reopen` | 없음 | 바뀐 상세 |

수정은 전체 값을 덮어쓴다. 보내지 않은 항목은 비워진다.

### 에러

| 상태 | 코드 | 경우 |
|---|---|---|
| 400 | `COMMON-001` | 잘못된 값, `version` 없음, 숫자가 아닌 공고 ID |
| 400 | `RECRUITMENT-001` | 공개에 필요한 값 누락 |
| 400 | `RECRUITMENT-002` | 일정 순서 오류, 바꾼 접수 마감이 현재 이전 |
| 401 | `AUTH-001` 등 | 로그인 필요, 토큰 만료·무효 |
| 403 | `AUTH-002`, `AUTH-004`, `AUTH-005` | 운영진이 아님, 이용 제한, CSRF 오류 |
| 404 | `RECRUITMENT-003` | 없는 공고, 삭제한 공고 |
| 409 | `RECRUITMENT-004` | 지금 상태에서 할 수 없는 작업 |
| 409 | `RECRUITMENT-005` | 다른 운영진이 먼저 수정 |

## 규칙

| 작업 | 되는 조건 |
|---|---|
| 임시저장 공고 수정 | 모든 값을 바꿀 수 있다. 공개로 바꿀 때는 등록과 같은 검사 |
| 공개 공고 수정 | 기수·지원 파트·모집 구분은 그대로여야 하고, 임시저장으로 되돌릴 수 없다 |
| 조기 마감 | 모집 중(`OPEN`) |
| 다시 모집 | 조기 마감했고 접수 마감 전 |
| 삭제 | 삭제하지 않은 공고 |

- 이미 공개한 공고는 접수 마감을 **바꿀 때만** 마감이 현재 이후인지 확인한다. 접수가 끝난 공고의 발표일을 고칠 수 있어야 한다.
- 조기 마감한 공고는 마감 일시를 고쳐도 계속 마감이다. 다시 모집을 해야 열린다.
- 삭제는 `deleted_at` 만 기록한다. 지원서가 공고를 참조하므로 행을 지우지 않는다.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| 변경할 때 행을 잠금(`PESSIMISTIC_WRITE`) | 동시에 들어온 요청을 차례로 처리해, 뒤의 요청이 앞의 결과를 보고 판단한다. 커밋 시점의 낙관적 잠금 예외를 따로 처리하지 않아도 된다 | `@Version` 예외를 전역 핸들러에서 409 로 변환 |
| 수정에만 `version` 을 받음 | 화면을 오래 열어 두고 저장하면 다른 사람의 변경을 덮어쓴다 | 마감·삭제에도 받기. 이 작업들은 현재 상태만 보면 된다 |
| 임시저장은 기수·파트·모집 구분 변경 허용 | 명세는 "파트, 모집 구분 변경 불가"지만, 임시저장까지 막으면 파트 없이 저장한 공고를 공개할 수 없다 | 처음 저장한 값으로 고정 |
| 공개 후 기수 고정 | 지원서가 기수를 복사해 가고 "한 기수 1회 제출" 규칙의 기준이다 | 수정 허용 |
| `PUT` 으로 전체 값 수정 | 화면이 전체 입력값을 저장하는 방식이고, 비운 항목을 구분하기 쉽다 | `PATCH` 로 바뀐 값만 |
| 마감·다시 모집·수정은 바뀐 상세를 응답 | 새 상태와 `version` 을 다시 조회하지 않고 쓴다 | ID 만 응답 |

## 검증

- `./gradlew clean build` → `test` 343개, 시간대별 회원 시간 테스트 8개 통과, 0개 실패.
- 단위 테스트 `RecruitmentChangeTest`: 고정 항목 변경 거절, 접수가 끝난 공고의 발표일 수정, 바꾼 마감 검사, 임시저장 공개, 마감·다시 모집의 경계.
- 통합 테스트 `AdminRecruitmentManageIntegrationTest`: 저장값과 `version`, 오래된 `version` 과 동시 수정(하나만 성공), 삭제 후 404 와 지원서 보관, 마감·다시 모집, 권한·CSRF, Swagger 문서.
- 기존 테스트 2곳의 기대값을 고쳤다: 공고 경로의 CORS 허용 메서드, Swagger 그룹의 경로 목록.
- Swagger UI 나 실제 프론트에서 호출해 보지는 않았다.

## 남은 이슈

- 조기 마감한 공고의 제출 차단은 지원하기 API 에서 모집 상태를 확인해야 한다.
- 발표 관리(5.3.2)는 공고의 발표 일시를 읽어야 수정이 반영된다.
- 추가 일정(사전 과제, 코딩 테스트 등)은 만들지 않았다.

closes #64
