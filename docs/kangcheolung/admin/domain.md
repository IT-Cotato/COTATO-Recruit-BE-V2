# 데이터 모델

`src/main/resources/db/migration/`(V1~V5) 기준이다. 엔터티를 만든 배경은 [56](../backend/56-domain-entities.md)에 있다.
★ 는 내 담당 기능이 쓰고 바꾸는 테이블이다.

## ERD

```mermaid
erDiagram
    members ||--o{ member_role_histories : "대상"
    members |o--o{ member_role_histories : "변경자"
    members ||--o{ recruitments : "등록·수정"
    members ||--o{ application_forms : "저장"
    members ||--o{ stored_files : "업로드"
    members ||--o{ applications : "지원"
    recruitments ||--o{ recruitment_schedules : "추가 일정"
    recruitments ||--o{ applications : "지원 대상"
    application_forms ||--o{ applications : "작성한 양식"
    applications ||--o{ application_evaluations : "개인 평가"
    applications ||--o{ screening_results : "합격 여부"
    recruitments ||--o{ screening_completions : "심사 완료"
    recruitments ||--o{ announcements : "발표 문구"
    stored_files |o--o{ announcements : "상단 이미지"
    stored_files ||--o{ banners : "이미지"
    faq_categories ||--o{ faqs : "구분"
    mail_templates |o--o{ mails : "템플릿"
    mails ||--o{ mail_recipients : "받는 사람"
```

`contact_links`, `pre_subscribers`는 다른 테이블을 참조하지 않는다. 로그인 세션 테이블(V2)은 그림에서 뺐다.

## ★ recruitments

| 컬럼 | 타입 | 내용 |
|---|---|---|
| `generation` | INT | 기수 |
| `part` | VARCHAR(30) | `PRODUCT_MANAGER`, `DESIGN`, `FRONTEND`, `BACKEND` |
| `recruitment_type` | VARCHAR(20) | `REGULAR`, `ADDITIONAL` |
| `title` | VARCHAR(50) | 제목 |
| `regular_session`, `activity_period` | VARCHAR(100) | 정기 세션, 활동 기간 |
| `content` | MEDIUMTEXT | 모집 상세 HTML |
| `application_start_at`, `application_end_at` | DATETIME(6) | 접수 기간 |
| `document_result_at`, `final_result_at` | DATETIME(6) | 서류·최종 발표 |
| `interview_start_date`, `interview_end_date` | DATE | 면접 |
| `publish_status` | VARCHAR(20) | `DRAFT`, `PUBLISHED` |
| `closed_early_at`, `deleted_at` | DATETIME(6) | 조기 마감, 삭제 시각 |
| `created_by`, `updated_by` | BIGINT | 회원 FK |
| `version` | BIGINT | 동시 수정 확인 |

임시저장을 위해 입력 컬럼은 `NULL`을 허용한다. 공개 조건은 서비스가 검사한다. 모집 상태는 컬럼이 아니라 계산한 값이다.

`recruitment_schedules`(이름 50자, 시작, 종료, 순서)는 테이블만 있고 API가 없다.

## ★ application_forms

| 컬럼 | 내용 |
|---|---|
| `part` | 파트 |
| `version_no` | 파트 안의 버전. `(part, version_no)` 유일 |
| `terms_version` | 개인정보 약관 버전 |
| `content` | JSON. 5단계 양식 전체 |
| `saved_by` | 저장한 회원 |

저장할 때마다 새 행을 만들고 기존 행은 고치지 않는다. `content`의 JSON 구조는 노션 '엔터티' 페이지에 초안이 있고, 지원서 작성·열람 담당과 합의해야 한다.

| 키 | 단계 | 항목 |
|---|---|---|
| `basicInfo` | 기본 정보 | `key`, `label`, `type`, `required`, `placeholder`, `options`, `allowEtc`, `row`(같은 값이면 한 행) |
| `essays` | 자기소개서 | `key`, `question`, `guide`, `maxLength`, `countSpaces`, `required` |
| `submissions` | PDF·링크 | `key`, `label`, `type`(`LINK`·`FILE`), `inputCount` 또는 `maxFiles`·`maxSizeMb`, `required` |
| `checks` | 지원 전 확인 | `key`, `question`, `type`, `required` |
| `privacy` | 개인정보 동의 | `consentText`, `rows`(`item`, `purpose`, `retention`), `footer` |

`key`는 항목의 고정 이름이고, 지원서의 답변(`applications.answers`)이 이 값으로 연결된다.

## ★ stored_files

| 컬럼 | 내용 |
|---|---|
| `object_key` | 버킷 안의 경로 (유일, 대소문자 구분) |
| `original_name`, `content_type`, `size_bytes` | 파일 속성 |
| `page_count` | PDF 페이지 수 |
| `public_access` | 로그인 없이 볼 수 있는지 |
| `uploaded_by` | 올린 회원 |

## ★ members, member_role_histories

| 컬럼 | 내용 |
|---|---|
| `google_sub` | Google 계정 식별자 (유일) |
| `email`, `display_name` | 이메일, 표시 이름 |
| `role` | `MEMBER`, `ADMIN`, `MASTER` |
| `status` | `ACTIVE`, `BLOCKED` |
| `role_version` | 권한 변경 충돌 확인 |
| `master_slot` | 마스터일 때만 1. 유일 키로 한 명만 허용 |

**기수 컬럼은 없다.** 5.6의 기수 필터를 만들려면 마이그레이션이 필요하다.

`member_role_histories`는 대상, 변경자, 이전·이후 권한, 변경 유형(`INITIAL_MASTER`·`GRANT_ADMIN`·`REVOKE_ADMIN`), 시각을 남긴다.

## 내 데이터를 읽는 테이블

| 테이블 | 핵심 |
|---|---|
| `applications` | 공고·회원·**양식 버전**을 참조. `DRAFT`/`SUBMITTED`. 기수와 파트는 복사해 둔다. 답변은 JSON |
| `application_evaluations` | 운영진 개인 평가와 메모(300자). 지원서×평가자 1건 |
| `screening_results`, `screening_completions` | 1차(`DOCUMENT`)·2차(`INTERVIEW`) 결과와 완료 |
| `announcements` | 공고×결과 유형 1건. 상단 이미지는 `stored_files` |
| `banners` | 위치(`LOGIN`·`MYPAGE`·`HOME`)마다 1건. 이미지는 `stored_files` |

## DB에서 막는 규칙

| 규칙 | 방법 |
|---|---|
| 한 회원은 공고마다 지원서 1개 | 유일 키 |
| 제출은 한 기수에 1번 | 생성 컬럼 `submitted_generation` + 유일 키 |
| 마스터는 1명, 최초 지정 이력도 1건 | 생성 컬럼 + 유일 키 |
| 양식 버전 중복 금지 | `(part, version_no)` 유일 키 |
| enum 값 제한 | CHECK |

## 인덱스

`recruitments`는 PK와 FK 인덱스만 있다. 공고는 기수마다 몇 건이라 전부 읽어 애플리케이션에서 거른다.
`members`와 `member_role_histories`에는 목록 정렬용 인덱스가 있다.

## 마이그레이션 규칙

적용된 파일은 고치지 않는다. 바꿀 일이 생기면 `V6__...sql`을 추가하고 엔터티를 함께 고친다.
`develop`에 머지하고 CI가 성공하면, 서버가 새 이미지를 띄우면서 운영 DB에 적용한다. 머지만으로 적용됐다고 보지 말고 배포 성공을 확인한다.
배포가 실패해도 이미 적용된 마이그레이션은 남을 수 있고, 앱을 되돌려도 스키마는 되돌아가지 않는다.
