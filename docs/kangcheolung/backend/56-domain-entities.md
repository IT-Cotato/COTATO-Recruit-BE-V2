# 도메인 엔터티와 테이블 생성 (이슈 #56 · PR #57)

| 항목 | 내용 |
|---|---|
| 작성 | 2026-12-27 |
| 브랜치 | `feat/56-domain-entities` → `develop` |
| 커밋 | `b4e9bb3` (마이그레이션), `8add534` (엔터티) |
| 변경 | 엔터티 17개, enum 2개, `V5__create_recruit_domain_tables.sql` |

## 배경

지원서, 심사, 발표, 메일이 서로의 데이터를 읽는다. 여러 명이 나눠 개발하기 전에 테이블 모양을 먼저 맞추려고 전체 엔터티를 한 번에 만들었다.
리포지토리, 서비스, API 는 넣지 않았다. 생성·변경 메서드도 각 기능을 만들 때 추가한다.

## 만든 것

| 패키지 (`domain/`) | 엔터티 | 담는 것 |
|---|---|---|
| `recruitment` | `Recruitment`, `RecruitmentSchedule` | 모집 공고, 추가 일정 |
| `form` | `ApplicationForm` | 파트별 지원서 양식의 버전 |
| `application` | `Application` | 지원자가 쓴 지원서 |
| `review` | `ApplicationEvaluation`, `ScreeningResult`, `ScreeningCompletion` | 개인 평가, 합격 여부, 심사 완료 |
| `announcement` | `Announcement` | 결과별 발표 문구 |
| `content` | `FaqCategory`, `Faq`, `Banner`, `ContactLink` | 화면 콘텐츠 |
| `mail` | `MailTemplate`, `Mail`, `MailRecipient`, `PreSubscriber` | 템플릿, 발송, 받는 사람, 사전 알림 |
| `file` | `StoredFile` | 업로드한 파일의 위치와 속성 |

모든 필드에 뜻을 `//` 주석으로 적었다.

enum 14개는 각 도메인의 `enums` 패키지에 파일로 두고, 값마다 한국어 뜻을 `description` 으로 갖는다. DB 와 API 값은 enum 이름 그대로다. 처음에는 대부분 엔터티 안에 선언했다가 옮겼다.

## 설계 결정

| 결정 | 이유 |
|---|---|
| 지원서 양식을 버전마다 JSON 한 건으로 저장 | 저장이 5단계 전체 단위이고, 작성 중인 지원서는 시작할 때의 양식을 끝까지 써야 한다. 문항별 테이블은 버전마다 전체 행을 복사해야 한다 |
| 답변도 JSON 으로 저장 | 양식에 따라 항목이 달라진다. 목록·검색에 필요한 이름과 학교만 컬럼으로 뺐다 |
| 함께 저장하고 지우는 묶음만 JPA 연관관계 | 도메인 사이의 결합을 줄인다. 나머지는 ID 를 저장하고 참조 무결성은 FK 로 지킨다 |
| 모집 상태를 저장하지 않음 | 시각에 따라 자동으로 바뀌어야 한다. 저장하면 갱신하는 작업이 따로 필요하다 |
| 공고는 `deleted_at` 으로 삭제 표시 | 공고를 삭제해도 제출된 지원서는 남아야 한다 |

## DB 에서 막는 규칙

| 규칙 | 방법 |
|---|---|
| 임시저장은 여러 개, 제출은 한 기수에 한 번 | 생성 컬럼 `submitted_generation` 과 `(member_id, submitted_generation)` 유일 키. 엔터티에는 매핑하지 않았다 |
| 한 회원은 공고마다 지원서 1개 | 유일 키 |
| 예비합격은 2차 심사에만, 예비 순위는 예비합격일 때만 1 이상 | CHECK |
| FAQ 구분·메일·공고를 지우면 딸린 행도 삭제 | `ON DELETE CASCADE` |
| 메일 템플릿을 지워도 발송 내역은 남음 | `ON DELETE SET NULL`, 이름은 `template_name` 에 복사 |

예비 순위의 파트 내 중복, 심사 완료 후 수정 금지, 문의 링크 5개 제한은 DB 에 넣지 않았다. 서비스에서 검사한다.

## 명세에 없어 가정한 것

- 추가 모집에도 다시 지원할 수 없다.
- 심사 완료와 발표는 공고 단위다.
- 운영진 개인 평가는 1차·2차 구분 없이 지원서당 하나다.
- 추가 일정은 명세에는 있지만 최신 시안에서 `[일정 추가]` 버튼이 보이지 않는다. 없애기로 하면 `recruitment_schedules` 를 지우는 마이그레이션을 추가한다.

아직 저장할 곳이 없는 것: 회원의 기수, 지원서 문항에 보여줄 OT 날짜.

## 바꾸고 싶을 때

`develop` 에 머지하면 서버에 자동 배포되면서 V5 가 적용된다. 그 뒤에는 V5 를 고치지 않고 `V6__...sql` 을 추가한 뒤 엔터티를 같이 고친다.

## 검증

- `./gradlew clean build` → 281개 통과, 0개 실패.
- MySQL 8.4(Testcontainers)에 V5 를 적용하고 19개 엔터티(기존 2개 포함)의 저장·조회, 제출 유일 제약, 예비 순위 CHECK, 삭제 연쇄를 임시 테스트로 확인했다. 임시 테스트는 커밋하지 않았다.
- 빌드 중 한 번 `MasterBootstrapServiceTest.concurrentRequestsForDifferentMembersCommitOnlyOneMatchingPair` 가 DB 교착(deadlock)으로 실패했다. 그 클래스만 이 브랜치와 `develop` 에서 6번씩 다시 실행해 모두 통과했다. 원인은 확정하지 못했다.
- 로컬 MySQL 과 운영 DB 에는 적용해 보지 않았다.
