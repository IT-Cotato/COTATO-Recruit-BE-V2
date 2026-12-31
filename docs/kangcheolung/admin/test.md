# ADMIN 테스트 기준

## 방법

| 종류 | 대상 |
|---|---|
| 단위 | 엔터티의 규칙 (공개 조건, 상태, 변경 가능 여부) |
| 통합 | API 전체 흐름. MySQL 8.4(Testcontainers), 권한, CSRF, CORS, Swagger 문서 |

```bash
./gradlew build
```

Docker만 켜져 있으면 된다(Testcontainers). 로컬 MySQL과 `.env`는 필요 없다.
마지막으로 적어 둔 결과는 `test` 343개와 시간대별 회원 시간 테스트 8개 통과, 0개 실패다 ([64](../backend/64-recruitment-manage.md#검증), 2026-12-29).

## 모집 공고 ✅

| 검증 항목 | 테스트 |
|---|---|
| 공개 조건: 필수값, 일정 순서, 한국 날짜 비교, 빈 임시저장 | `RecruitmentDetailsTest` |
| 상태 경계(접수 시작·마감), 조기 마감, D-N | `RecruitmentStatusTest` |
| 고정 항목, 마감 검사, 마감·다시 모집 경계 | `RecruitmentChangeTest` |
| 등록: UTC 저장, 오류 코드, 제목 50·51자, 권한·CSRF | `AdminRecruitmentIntegrationTest` |
| 조회: 건수·정렬, 조건 조합, 지원자 수, 404 | `AdminRecruitmentQueryIntegrationTest` |
| 변경: 오래된 `version`, 동시 수정 1건만 성공, 삭제 후 지원서 보관 | `AdminRecruitmentManageIntegrationTest` |
| 로컬 HTTPS 프론트의 CORS | `JwtLocalCorsIntegrationTest` |

## 회원 권한 ✅ (팀원)

| 검증 항목 | 테스트 |
|---|---|
| 목록·필터·검색 | `AdminMemberListIntegrationTest` |
| 권한 변경, 본인·마스터 보호, 충돌 | `AdminMemberRoleIntegrationTest` |
| 변경 이력 | `AdminMemberRoleHistoryIntegrationTest` |

## 예정 ⬜

| 검증 항목 | 기능 |
|---|---|
| 형식·크기 경계(5MB, 5MB+1), 형식을 속인 파일, 권한, 비공개 파일 접근 차단 | 파일 업로드 |
| 저장할 때마다 새 버전, 이전 버전 불변, 작성 중 지원서의 버전 유지 | 지원서 양식 |
| 제한 경계: 선택지 2·10개, 10문항, 질문 200자, 링크 칸 3개, 표 1행 | 지원서 양식 |
| 동시 저장, 4개 파트 함께 적용의 원자성 | 지원서 양식 |
| 기수 필터와 건수 | 회원 |

## 아직 확인하지 않은 것

- Swagger UI나 실제 프론트에서 어드민 API를 호출해 보지 않았다.
- 모집 상세 HTML의 스크립트 처리.
