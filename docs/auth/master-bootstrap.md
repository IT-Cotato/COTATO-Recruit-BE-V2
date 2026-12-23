# 최초 마스터 지정

Google로 가입한 회원은 항상 `MEMBER`에서 시작한다. 최초 마스터는 배포 후 운영자가 별도의 대화형 명령을 실행해 한 명만 지정한다. 앱 시작, 재배포, Google 재로그인으로는 권한이 바뀌지 않는다. 명령을 호출하는 HTTP API와 상시 설정값은 없다.

## 배포 전 확인

- MySQL 백업과 복구 절차를 확인한다. 기존 환경에서는 아래 쿼리로 마스터 수를 점검한다. 차단 계정도 집계한다.
- 0명이면 배포 후 최초 지정이 가능하다. 1명이면 기존 계정을 유지하며 과거 이력을 추정해 추가하지 않는다. 2명 이상이면 배포를 보류하고 계정 소유자와 기존 권한부터 확인한다. V3의 유일 제약을 적용할 수 없는 상태이다.
- V3은 `members.role_version`(초기값 0)과 단일 마스터 제약을 추가한다. V4는 `member_role_histories`를 생성한다. 서버의 Flyway 마이그레이션이 두 버전 모두 성공한 후 명령을 사용한다. 명령 자체는 마이그레이션을 실행하지 않는다.

```sql
SELECT COUNT(*) AS master_count FROM members WHERE role = 'MASTER';
```

## 최초 지정 절차

서버와 마스터 명령은 모두 [UTC JVM 검사](member-time-repair.md#앱-실행과-응답-시각)를 통과해야 한다. 기본 이미지의 `TZ=UTC`를 유지한다. 시간대 오류가 표시되면 DB 연결과 입력 전에 중단된 상태이므로 실행 환경부터 확인한다.

1. 대상자가 실제 Google 계정으로 가입한 뒤 본인 계정과 회원 ID를 확인한다. 회원 ID는 재발급 응답의 `data.member.memberId` 또는 `GET /api/auth/me`의 `data.memberId`이다.
2. 권한 있는 운영자가 대상자의 신원과 대상 환경을 독립적으로 확인한다. 보호된 DB 관리 경로에서 해당 회원의 `google_sub`, `role = 'MEMBER'`, `status = 'ACTIVE'`를 대조한다. 이메일 또는 표시 이름만 보고 지정하지 않는다. Google 식별자를 프론트 응답, 채팅, 티켓, 명령행 인자, 환경변수에 남기지 않는다.
3. 배포된 앱과 같은 이미지·DB 설정으로 아래 명령을 한 번 실행한다. 예시는 이 저장소의 Docker Compose 환경이다. 별도 JVM이 뜨므로 메모리 여유를 먼저 확인한다.
4. 화면에 표시되지 않는 두 프롬프트에서 회원 ID, Google sub를 순서대로 입력한다. 대소문자와 공백까지 정확히 일치해야 한다. 두 번째 입력 직후 검증과 지정이 진행된다. 대화형 터미널이 필요하다.

```bash
docker exec -it recruit-app java -Xmx256m -jar /app/app.jar bootstrap-master
```

| 종료 코드 | 결과 | 후속 조치 |
| --- | --- | --- |
| 0 | `INITIALIZED` | 아래 사후 조회와 본인 `/me`에서 확인한다. |
| 0 | `ALREADY_INITIALIZED` | 일치한 활성 회원이 이미 마스터이다. 추가 이력과 버전 변경은 없다. |
| 2 | 입력 오류, 인자 추가 또는 터미널 없음 | 명령과 입력 형식을 확인한다. |
| 1 | 대상 불일치·차단·부적격, 기존 마스터·최초 지정 이력, 동시 실행 충돌 또는 DB 오류 | 아래 조회로 현재 상태와 연결 환경을 확인한다. 자동 반복하지 않는다. |

## 반영 단위와 사후 확인

`findByIdForUpdate`가 대상 행을 잠근다. 활성 일반 회원의 권한을 `MASTER`로 바꾸고 `version`, `role_version`을 각각 1 증가시킨다. 같은 MySQL 트랜잭션에서 `SYSTEM` 주체의 `INITIAL_MASTER` 이력을 기록한다. 이력 INSERT가 실패하면 먼저 실행된 회원 UPDATE도 롤백한다. 서로 다른 대상을 동시에 지정해도 `master_slot` 유일 제약이 두 번째 마스터를 차단한다.

```sql
SELECT COUNT(*) AS master_count FROM members WHERE role = 'MASTER';
SELECT COUNT(*) AS initial_history_count
FROM member_role_histories WHERE change_type = 'INITIAL_MASTER';
SELECT COUNT(*) AS matching_count
FROM members m JOIN member_role_histories h ON h.target_member_id = m.id
WHERE m.role = 'MASTER' AND h.actor_type = 'SYSTEM' AND h.actor_member_id IS NULL
  AND h.change_type = 'INITIAL_MASTER' AND h.previous_role = 'MEMBER'
  AND h.new_role = 'MASTER' AND h.role_version = m.role_version;
```

정상 신규 지정 직후 세 값은 모두 1이다. 기존 마스터가 V3 이전부터 있었다면 이력이 없을 수 있다. 재로그인은 일반 `version`만 변경하며 권한 버전을 유지한다. 로그인 중인 사용자는 `GET /api/auth/me`로 현재 권한을 다시 조회할 수 있다.

## 장애와 복구

- 터미널 연결이 끊기면 커밋 여부를 단정할 수 없다. 사후 조회를 먼저 하고 동일한 계정만 재확인한다.
- 현재 마스터가 없는데 최초 지정 이력이 남아 있으면 재지정을 거부한다. 이력 삭제, 유일 제약 해제, 자동 재승격을 하지 않는다. 계정 차단·유실·오지정은 별도 승인된 복구 절차로 처리한다.
- MySQL DDL과 마스터 지정은 서로 다른 작업이다. V3 성공 후 V4 실패 시 V3은 남을 수 있다. Flyway 이력과 실제 스키마를 대조해 실패 원인을 해결한 뒤 배포를 재개한다. 앱 버전을 되돌려도 이미 커밋된 권한과 이력은 유지된다.
- [운영진 권한 부여·회수](google-login.md#회원-권한-변경)는 활성 운영진과 마스터가 수행한다. 최초 지정과 구분하여 `actor_type=MEMBER`, 요청자 ID, 대상 ID, 이전·이후 권한, `GRANT_ADMIN` 또는 `REVOKE_ADMIN`, 권한 버전과 UTC 시각을 기록한다.
- [권한 변경 이력 조회](google-login.md#회원-권한-변경-이력)에서 `changeType=INITIAL_MASTER`로 최초 지정 이력을 조회할 수 있다. 기존 마스터가 이력 도입 전에 지정된 경우 결과는 비어 있을 수 있다.
- 이력은 애플리케이션에서 추가와 조회만 허용한다. DB 관리자의 직접 변경을 막는 별도 감사 저장소는 포함하지 않는다.
