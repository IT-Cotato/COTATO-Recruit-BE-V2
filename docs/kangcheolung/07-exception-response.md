# 예외 응답 버그 두 건 수정 (이슈 #7 · PR #8)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-11-23, `develop` |
| 브랜치 | `fix/7-exception-response` |
| 커밋 | `4d2acf7` |
| 변경 | `GlobalExceptionHandler` 1개, +4 / -2 |

## 배경

[03-base-setup.md](03-base-setup.md) 에서 만든 공통 예외 처리에서 두 가지 문제를 찾았다.

## 문제 1: 직접 지정한 메시지가 응답에 안 나옴

| 구분 | 내용 |
|---|---|
| 증상 | `throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "직접 지정한 메시지")` 를 던져도 응답 `message` 는 "잘못된 요청입니다." 였다. 서버 로그에는 지정한 메시지가 찍혔다 |
| 원인 | `handleRecruitException` 이 `ErrorResponse.of(e.getErrorCode(), request)` 로 응답을 만들어 예외의 메시지를 버렸다 |
| 수정 | `ErrorResponse.of(e.getErrorCode(), e.getMessage(), request)` |

메시지를 지정하지 않은 예외는 생성자가 `ErrorCode` 의 기본 메시지를 `super` 에 넘기므로, `e.getMessage()` 를 써도 응답이 이전과 같다.

## 문제 2: 필수 파라미터 누락이 500

| 구분 | 내용 |
|---|---|
| 증상 | `@RequestParam` 필수 값을 빼고 호출하면 500(`COMMON-002`)이 나오고 `ERROR` 로그가 남았다 |
| 원인 | `MissingServletRequestParameterException` 을 처리하는 핸들러가 없어 마지막 `Exception` 핸들러로 떨어졌다 |
| 수정 | 400 을 내리는 `handleBadRequest` 의 대상에 추가 |

```java
@ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class
})
```

## API 변경

| 상황 | 전 | 후 |
|---|---|---|
| 메시지를 지정한 `RecruitException` | 기본 메시지 | 지정한 메시지 |
| 필수 파라미터 누락 | 500 `COMMON-002` | 400 `COMMON-001` |

## 설계 결정

- 새 핸들러를 만들지 않고 기존 400 핸들러의 대상에 추가했다. 응답 모양이 같아야 하기 때문이다.
- 400 은 `WARN`, 500 은 `ERROR` 로 남긴다. 클라이언트 잘못이 서버 오류로 집계되지 않게 한다.

## 검증

컨트롤러가 없던 때라, 확인용 임시 컨트롤러(`/test/**`)를 만들어 호출한 뒤 삭제했다.

| 호출 | 결과 |
|---|---|
| 메시지를 지정한 예외 | 400, 지정한 메시지 |
| 필수 파라미터 누락 | 400, `WARN [BadRequest]` |
| success / created | 200 / 201 |
| 업무 예외 / 서버 예외 | 400 / 500 |
| 타입 불일치, 깨진 JSON, 빈 이름 | 400 ("이름은 필수입니다.") |
| 잘못된 메서드 / 없는 경로 | 405 / 404 |

`./gradlew cleanTest build` 성공.

## 남은 이슈

- 예외 핸들러의 자동 테스트는 이 PR 에서 추가하지 않았다.
- 도메인별 `ErrorCode` 는 도메인을 만들 때 추가한다. (인증 코드는 #25 에서 추가됨)

closes #7
