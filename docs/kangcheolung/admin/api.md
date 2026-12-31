# ADMIN API 목록

내 담당 API와, 어드민 화면이 함께 쓰는 인증·회원 API다. 상세 요청·응답은 링크한 문서와 Swagger를 본다.

- 운영: `https://recruit-api.cotato.kr` / 로컬: `http://localhost:8080`
- Swagger: `/swagger-ui/index.html`
- 프론트에 전달할 명세: [api-spec-front.md](api-spec-front.md)

## 공통

- 인증은 Google 로그인이다. 기본은 세션 쿠키이고, `jwt,redis` 프로필이면 Bearer Access Token을 쓴다. ([로그인](../../auth/google-login.md))
- `POST`·`PUT`·`PATCH`·`DELETE`에는 `X-CSRF-TOKEN` 헤더가 필요하다. 토큰은 `GET /api/auth/csrf`로 받는다.
- ID는 문자열로 돌려준다.

성공:

```json
{ "success": true, "status": 200, "data": {}, "timestamp": "2027-01-02 10:00:00" }
```

실패:

```json
{ "success": false, "status": 404, "code": "RECRUITMENT-003", "message": "모집 공고를 찾을 수 없습니다.", "method": "GET", "path": "/api/admin/recruitments/1", "timestamp": "2027-01-02 10:00:00" }
```

## 인증 (팀원 구현)

| 메서드 | 경로 | 용도 |
|---|---|---|
| GET | `/oauth2/authorization/google` | 로그인 시작 |
| GET | `/api/auth/me` | 내 정보 (상단 바의 이름·권한) |
| GET | `/api/auth/csrf` | CSRF 토큰 |
| POST | `/api/auth/logout` | 로그아웃 |
| POST | `/api/auth/refresh` | 토큰 재발급 (JWT 모드만) |

## 모집 공고 ✅

| 메서드 | 경로 | 용도 | 명세 | 문서 |
|---|---|---|---|---|
| GET | `/api/admin/recruitments` | 목록과 건수. `part`, `status`, `generation`, `keyword` | 5.2.1, 5.2.1.1 | [62](../backend/62-recruitment-query.md) |
| GET | `/api/admin/recruitments/{recruitmentId}` | 상세 (수정 화면) | 5.2.1.4 | [62](../backend/62-recruitment-query.md) |
| POST | `/api/admin/recruitments` | 등록, 임시저장 (`publishStatus`) | 5.2.1.3 | [60](../backend/60-recruitment-create.md) |
| PUT | `/api/admin/recruitments/{recruitmentId}` | 전체 수정 (`version` 필수) | 5.2.1.4 | [64](../backend/64-recruitment-manage.md) |
| DELETE | `/api/admin/recruitments/{recruitmentId}` | 삭제 표시 | 5.2.1.5 | [64](../backend/64-recruitment-manage.md) |
| POST | `/api/admin/recruitments/{recruitmentId}/close` | 조기 마감 | 5.2.1.2.1 | [64](../backend/64-recruitment-manage.md) |
| POST | `/api/admin/recruitments/{recruitmentId}/reopen` | 다시 모집 | 5.2.1.2.2 | [64](../backend/64-recruitment-manage.md) |

## 회원 권한 ✅ (팀원 구현)

| 메서드 | 경로 | 용도 |
|---|---|---|
| GET | `/api/admin/members` | 목록과 건수. `role`(`ALL`·`ADMIN`·`MEMBER`), `keyword`, `page`, `size` |
| PATCH | `/api/admin/members/{memberId}/role` | 권한 변경. `role`, `expectedRoleVersion` |
| GET | `/api/admin/members/role-histories` | 변경 이력 |

요청·에러는 [로그인·권한 문서](../../auth/google-login.md)에 있다.

## 예정 ⬜

경로는 노션에 적어 둔 안이고 구현할 때 확정한다.

| 메서드 | 경로 | 용도 | 명세 |
|---|---|---|---|
| POST | `/api/admin/files` | 이미지 업로드 (JPG, PNG, 5MB). 파일 ID와 URL 반환 | 공통 |
| GET | `/api/files/{fileId}` | 공개 이미지 보기 | 공통 |
| GET | `/api/admin/application-forms/{part}` | 파트의 최신 양식 | 5.2.2 |
| PUT | `/api/admin/application-forms/{part}` | 5단계 전체 저장 (새 버전) | 5.2.2.0 |
| GET | `/api/admin/members` 확장 | 기수 필터와 기수별 건수 | 5.6 |

지원자 PDF 업로드는 지원하기 쪽 API이고 담당이 미정이다.

## 에러 코드

| 코드 | 상태 | 뜻 |
|---|---|---|
| `COMMON-001` | 400 | 잘못된 요청 (검증 실패, 형식 오류) |
| `COMMON-002` | 500 | 서버 내부 오류 |
| `COMMON-003` | 404 | 없는 경로 |
| `COMMON-004` | 405 | 지원하지 않는 메서드 |
| `AUTH-001` | 401 | 로그인 필요 |
| `AUTH-002` | 403 | 권한 없음 |
| `AUTH-004` | 403 | 이용 제한 계정 |
| `AUTH-005` | 403 | CSRF 토큰 없음·오류 |
| `AUTH-006` ~ `AUTH-010` | 401 | 토큰 만료·무효·재사용, 종료된 로그인 (JWT) |
| `AUTH-011` | 503 | 인증 저장소 사용 불가 |
| `MEMBER-001` | 404 | 없는 회원 |
| `MEMBER-002` / `003` | 403 | 본인 / 마스터는 변경 불가 |
| `MEMBER-004` | 409 | 권한이 이미 변경됨 |
| `MEMBER-005` | 409 | 차단 회원은 운영진으로 올릴 수 없음 |
| `RECRUITMENT-001` | 400 | 공개에 필요한 값 없음 |
| `RECRUITMENT-002` | 400 | 일정 순서 오류 |
| `RECRUITMENT-003` | 404 | 없는 공고, 삭제한 공고 |
| `RECRUITMENT-004` | 409 | 지금 상태에서 할 수 없는 작업 |
| `RECRUITMENT-005` | 409 | 다른 운영진이 먼저 수정 |
