# 회원 시각 점검과 선별 보정

회원과 권한 이력의 `DATETIME(6)`은 UTC를 기준으로 해석한다. 서울 JVM에서 UTC 기준 `LocalDateTime`을 바인딩하면 9시간이 빠지고, 같은 환경에서 조회할 때 9시간이 더해질 수 있다. 동일 앱의 응답만으로 저장 시각을 판정할 수 없다.

이 도구는 **실제로 UTC보다 9시간 이르게 저장된 근거가 있는 값**만 대상으로 한다. 회원 ID 하나에 여러 시각이 있어도 각각 따로 승인한다. 기본값, 수동 입력, 과거 배포본에서 작성한 값, `NULL`은 자동으로 고르지 않는다. 세션, JWT, Redis, Flyway 이력은 범위에서 제외한다.

## 앱 실행과 응답 시각

웹 서버와 `bootstrap-master`는 같은 `RecruitApplication.main`에서 분기 전에 JVM의 기본 시간대가 고정 UTC인지 확인한다. 서울 등 다른 시간대에서는 Spring 컨텍스트 생성, DB 연결과 회원 식별 정보 입력 전에 종료한다. 현재 오프셋만 0인 서머타임 지역도 허용하지 않는다.

- Docker 실행 이미지에는 `TZ=UTC`가 설정되어 있다. 컨테이너 환경이나 `JAVA_TOOL_OPTIONS`로 다른 시간대를 덮어쓰지 않는다. 별도 JVM에서 실행하는 마스터 명령에도 동일하게 적용한다.
- `./gradlew bootRun`과 기본 `test` 작업에는 `-Duser.timezone=UTC`가 적용된다. IDE에서 직접 실행할 때는 VM 옵션에 이 값을 추가한다. JAR 직접 실행 예시는 `java -Duser.timezone=UTC -jar app.jar`이다. 앱이 읽는 `.env` 파일은 JVM 기동 이후 로드되므로 이 검사를 대신하지 않는다.
- JDBC와 MySQL 연결 세션, 회원 감사 시계는 기존 UTC 설정을 유지한다. 성공·오류의 최상위 `timestamp`는 명시적으로 한국 시간으로 생성하며 회원의 `createdAt`은 UTC 오프셋을 유지한다.

| 같은 시점의 표현 예시 | 값 |
| --- | --- |
| MySQL DATETIME(6) | `2026-10-01 00:00:00.123456` |
| 재발급의 `data.member.createdAt` 및 내 정보의 `data.createdAt` | `2026-10-01T00:00:00.123456Z` |
| 성공·오류의 `timestamp` | `2026-10-01 09:00:00` |

위 표는 표현 방식의 예시이다. 실제 응답 시각과 회원 가입 시각은 서로 다른 사건이다.

## 로컬 검증

JDK 17과 로컬 Docker를 사용한다. 별도의 DB 주소나 계정 입력은 필요 없다. Testcontainers가 MySQL 8.4를 시작하고 종료한다.

```bash
./gradlew testMemberTimeSeoul testMemberTimeUtc
./gradlew test --tests com.cotato.recruit.domain.member.MemberTimeRepairTest
./gradlew build
```

- 두 Gradle 작업은 서로 다른 JVM에서 실행한다. 서울은 과거 오류를 재현하는 대조군이다. 테스트 전용 컨텍스트는 앱 진입점을 거치지 않으므로 과거 오류와 실제 진입 검사 거부를 각각 검증할 수 있다. UTC에서는 원문과 응답이 일치해야 한다. `check`와 `build`는 둘 다 실행한다.
- `MemberTimeZoneTest`는 로그인과 마스터 지정 서비스를 호출한다. MySQL에서 문자열로 읽은 시각과 회원 응답을 비교하고, 별도로 주입한 정상·오류 원문의 조회 결과를 확인한다.
- `MemberTimeRepairTest`는 컨테이너 안의 mysql 클라이언트로 실제 SQL 파일을 실행한다. 합성 데이터로 보정, 중복 요청, 동시 실행, 오류 시 전체 롤백, 정확한 원복을 검증한다.

## 1. 변경 없는 사전 점검

승인된 관리 경로의 새 조회 전용 연결에서 [inspect.sql](../../deploy/member-time/inspect.sql)만 실행한다. 배포 이미지, DB 연결 대상, 백업 및 복원 가능 여부는 별도로 확인한다. 이미 사용 중인 트랜잭션에서 새 트랜잭션을 시작하지 않는다.

```sql
SOURCE deploy/member-time/inspect.sql
```

출력은 집계뿐이다. 회원 수, 마스터 수, 이력 수, 시각 순서 위반, 컬럼별 전체·비어 있지 않은 값·가상 보정 시 미래가 되는 값의 수를 기록한다. 빈 테이블은 컬럼별 집계에서 행이 생기지 않는다. 조회 세션 오프셋은 앱 JVM의 시간대와 별도로 판단한다.

- 업무용 InnoDB 테이블 2개, DATETIME(6) 컬럼 4개, 자동 갱신 컬럼과 트리거 각각 0개를 확인한다. 트리거 메타데이터를 볼 권한이 없으면 0개로 단정할 수 없다. DBA가 확인하기 전에는 중단한다.
- 보호된 환경에서 원본을 마이크로초까지 보관한다. 가입은 최초 기록, 로그인은 마지막 인증 사건, 수정은 마지막 쓰기, 이력은 해당 권한 변경 사건과 당시 배포 설정을 대조한다. 재로그인은 가입 시각을 바꾸지 않는다.
- `+9h` 후 미래가 되지 않는다는 사실만으로 오류를 확정하지 않는다. 미확정 값이 있는 경우 일괄 전환을 보류하고 보정·제외 근거를 확정한다. 이력 원본의 물리적 정정이 허용되지 않으면 이 도구로 이력을 변경하지 않는다.

## 2. 별도 작업 준비와 승인

아래부터는 **DB를 변경하는 수동 작업**이다. 앱 기동, CI, Flyway, 배포 스크립트에서 운영 DB로 자동 실행하지 않는다. 복구 가능한 격리 복제본에서 먼저 전체 절차를 리허설한다.

1. 백업 복원과 원본 증빙 보존을 확인한다. 신규 UTC 이미지와 복귀용 구버전을 확보한다. 시간대가 다른 두 버전이 같은 데이터를 사용하지 않도록 배포 타이머·자동 복귀를 통제하고 요청, OAuth 콜백, CLI와 배치 쓰기를 중지한다. 진행 중인 트랜잭션 종료 후 사전 점검을 반복한다.
2. 별도 관리 연결에서 [ledger.sql](../../deploy/member-time/ledger.sql), [repair.sql](../../deploy/member-time/repair.sql) 순서로 한 번 설치한다. DDL은 암시적 커밋을 일으킬 수 있다. 부분 설치 시 개체 정의를 먼저 확인하고 기존 원장을 삭제하거나 재생성하지 않는다. MySQL 8.4와 mysql 클라이언트의 `DELIMITER` 지원이 필요하다.
3. 설치에는 테이블 및 루틴 생성 권한이 필요하다. 프로시저는 `SQL SECURITY INVOKER`로 호출자 권한을 사용한다. 실행 계정은 `EXECUTE`, 필요한 테이블 조회와 대상 시각·원장 상태 갱신 권한이 필요하다. 일반 앱 계정에는 도구 권한을 추가하지 않는다.
4. 원본, 버전, 근거 번호를 담은 작업 목록은 저장소·채팅·셸 이력 밖의 접근 제한된 위치에서 관리한다. DB에 등록할 때는 준비된 문장에 값을 바인딩한다. 증빙에는 비식별 참조 번호만 저장하며 승인자 및 대조 자료는 별도 관리한다.

```sql
INSERT INTO ops_member_time_v1
    (batch_ref, field_name, record_id, member_id, expected_version,
     expected_role_version, original_at, evidence_ref)
VALUES (?, ?, ?, ?, ?, ?, ?, ?);
```

| field_name | record_id | member_id | expected_version | expected_role_version |
| --- | --- | --- | --- | --- |
| members.created_at / members.last_login_at / members.updated_at | 회원 PK | 같은 회원 PK | 동결 시 회원 version | 동결 시 회원 role_version |
| member_role_histories.created_at | 이력 PK | 이력의 target_member_id | 동결 시 대상 회원 version | 해당 이력의 role_version |

`original_at`은 별도 증빙과 대조한 DB 원문이다. `corrected_at`은 DB가 원본에 9시간을 더해 계산한다. 원장의 기본키는 `(field_name, record_id)`이다. 작업 번호를 바꾸어도 동일한 컬럼을 다시 등록할 수 없다.

독립적으로 확인한 스키마명, 공백 없는 배치 번호, 승인한 **컬럼 값 개수**를 사용한다. 실제 개수는 원장 재조회로 자동 채우지 않는다. 다음은 바인딩 예시이다. 개별 승인 후 전체 배치가 확정되기 전에는 호출하지 않는다.

```sql
UPDATE ops_member_time_v1 SET approved_at = UTC_TIMESTAMP(6)
WHERE batch_ref = ? AND field_name = ? AND record_id = ?
  AND original_at = ? AND evidence_ref = ? AND approved_at IS NULL;

SELECT COUNT(*) AS total, COUNT(approved_at) AS approved,
       COUNT(applied_at) AS applied, COUNT(reverted_at) AS reverted
FROM ops_member_time_v1 WHERE batch_ref = ?;
```

승인 변경은 건별 1행이어야 한다. 원장의 총수와 승인 수가 계획과 같고 적용·복구 수가 0인지 확인한다. 승인 이후에는 입력을 바꾸지 않는다. 원장은 DB 관리자에 의한 직접 변경까지 방지하지 않으므로 외부 원본과 대조 기록도 유지한다.

## 3. 배치 실행과 중단 기준

새 연결에서 `autocommit=1`로 한 작업씩 호출한다. 스키마명은 현재 연결의 `DATABASE()`를 그대로 전달하지 않고 작업 계획에서 독립적으로 가져온다. 같은 이름의 다른 서버도 있으므로 접속 대상도 확인한다. 아래는 준비된 문장의 인자 순서이다.

```sql
CALL ops_repair_member_time_v1(?, ?, ?, ?);
-- 계획상 스키마명, 배치 번호, 작업 이름, 승인된 컬럼 값 개수
```

| 작업 이름 | 실행 조건 | 결과 |
| --- | --- | --- |
| PREVIEW | 승인 완료, 미적용 | 실제 갱신과 검증 후 전체 ROLLBACK |
| APPLY | 미리보기 완료 및 원본 재대조 | 지정한 컬럼 및 원장의 applied_at을 한 트랜잭션으로 COMMIT |
| PREVIEW_REVERT | 적용 완료, 미복구 | 원복 가능 여부를 실제 갱신으로 검증하고 전체 ROLLBACK |
| REVERT | 복구 결정 및 원복 검증 완료 | 보관된 원본을 그대로 복원하고 reverted_at을 COMMIT |

미리보기도 쓰기 권한과 행 잠금을 사용한다. 읽기 전용 점검은 `inspect.sql`만 수행한다. 프로시저는 미리보기 수행 이력을 영구 저장하지 않는다. 작업자는 각 결과의 `action_taken`, `checked_cells`와 계획을 대조하고 별도 기록한다.

- 원장 행을 잠그고 현재 값, 회원, 버전, 이력 연결 및 승인 상태를 대조한다. 대상 누락, 미승인, 미래 시각, 재실행, 수량 불일치, 회원 시각 순서 위반 등은 전체 롤백한다. 행별로 성공한 SQL이 있어도 부분 적용하지 않는다.
- 역할·상태·버전·행 ID와 이력의 주체·전환 내용을 바꾸지 않는다. 적용 이후에는 원본, 승인 목록, DB 원문, 건수, 회원 및 이력 불변 필드와 UTC 앱 조회 결과를 다시 비교한다. 가입·로그인·수정 순서와 이력의 실제 사건 시각도 확인한다.
- 타임아웃·응답 유실 시 커밋 결과를 단정하지 않는다. 별도 연결에서 원장 상태와 업무 원문을 대조한다. 새 배치로 우회하지 않는다. 검증 전까지 트래픽과 자동 배포를 재개하지 않는다.

## 4. 동시 전환과 복구

**UTC 이미지를 배포하는 변경을 develop에 병합하기 전에** 운영 자동 배포와 이전 이미지 자동 복귀를 통제한다. develop 빌드가 성공하면 CD가 최신 이미지 태그를 갱신할 수 있다. 기존 데이터가 남아 있는 동안 새 앱이 자동으로 요청을 받지 않도록 한다.

보정된 데이터는 UTC 앱에서만 검증한다. 기존 서울 JVM은 정상 원문을 9시간 늦게 읽을 수 있고 UTC 앱은 미보정 원문을 9시간 이르게 읽는다. JVM 전환 자체는 DB 원문을 고치지 않는다. 이전 기록은 승인 목록에 따라 별도로 보정한다.

신규 앱 기동이나 읽기 검증이 실패하면 외부 쓰기를 계속 차단한 상태에서 원복을 미리 검증하고 원본 복원 후 구버전을 기동한다. 새 로그인 등으로 값 또는 회원 버전이 바뀌면 원복이 거부된다. 이 경우 재시도를 멈추고 백업과 신규 변경을 별도로 대조한다. 일괄 9시간 차감이나 운영 DB 전체 덮어쓰기는 하지 않는다. 전환과 복구가 끝나면 임시 실행 권한을 회수하고 보정 원장은 승인 기록과 함께 보존한다.
