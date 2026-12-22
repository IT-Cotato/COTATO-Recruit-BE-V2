# 서비스 JWT 발급과 검증

`jwt` 프로필은 `JwtTokenProvider` 빈만 추가한다. [Google 로그인](google-login.md), `/api/auth/me`와 로그아웃은 기존 JDBC 세션을 사용한다. 이 단계에서 HTTP 엔드포인트, 쿠키, Bearer 필터와 Redis 토큰 저장소는 변경하지 않는다.

## 키 준비와 실행

기본 실행과 테스트에는 운영 키가 필요하지 않다. `jwt`를 켤 때는 서로 다른 RSA 키 두 쌍을 사용한다. 개인키는 암호화되지 않은 PKCS#8 PEM, 공개키는 X.509 SubjectPublicKeyInfo PEM 형식이며 최소 2,048비트이다. 키가 누락되거나 서로 맞지 않거나 두 용도의 키가 같으면 앱 기동을 중단한다.

로컬에서만 사용할 키는 저장소 밖의 새 디렉터리에 생성한다. 아래 명령은 기존 MySQL과 Google 설정이 준비된 환경을 가정한다.

```sh
umask 077
key_dir=$(mktemp -d)
for purpose in access refresh; do
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$key_dir/$purpose.pem"
  openssl pkey -in "$key_dir/$purpose.pem" -pubout -out "$key_dir/$purpose-public.pem"
done

export JWT_ACCESS_PRIVATE_KEY_PATH="$key_dir/access.pem"
export JWT_ACCESS_PUBLIC_KEY_PATH="$key_dir/access-public.pem"
export JWT_REFRESH_PRIVATE_KEY_PATH="$key_dir/refresh.pem"
export JWT_REFRESH_PUBLIC_KEY_PATH="$key_dir/refresh-public.pem"
SPRING_PROFILES_ACTIVE=local,jwt ./gradlew bootRun
```

다음 실행에 같은 키가 필요하면 보호된 디렉터리에 보관하고 `.env`에는 경로만 기록한다. 임시 키는 검증이 끝나면 폐기한다. 모든 인스턴스가 같은 용도의 키를 공유해야 한다. 현재는 용도별로 키 한 쌍만 읽으므로 키를 교체하고 앱을 다시 시작하면 이전 서명의 토큰은 검증되지 않는다.

## 내부 호출 계약

| 메서드 | 처리 |
| --- | --- |
| `issueAccessToken(memberId, sid)` | 회원과 로그인에 대한 Access Token을 발급한다. |
| `issueRefreshToken(memberId, sid)` | 같은 회원·로그인에 대한 최초 Refresh Token을 세대 1로 발급한다. |
| `verifyAccessToken(raw)` / `verifyRefreshToken(raw)` | 해당 용도의 서명과 내용을 확인하고 Spring Security `Jwt`를 반환한다. 입력은 접두어 없는 원문이다. |
| `issueNextRefreshToken(currentToken)` | 기존 Refresh Token 검증 후 새 `jti`와 다음 세대로 후보를 만든다. `sub`, `sid`, 최초 `exp`는 유지한다. |

호출자가 로그인마다 새 UUID를 `sid`로 할당해 두 토큰에 함께 전달한다. `sub`는 양수인 내부 회원 ID의 문자열이며 `jti`는 발급마다 달라진다. 토큰에 이름, 이메일, 권한, Google 토큰을 넣지 않는다. 반환된 `Jwt`나 원문을 로그에 출력하지 않는다.

| 설정 | Access | Refresh |
| --- | --- | --- |
| 서명 | RS256 | RS256, 별도 키 |
| 헤더 `typ` / 본문 `token_type` | `at+jwt` / `ACCESS` | `rt+jwt` / `REFRESH` |
| `aud` | `cotato-recruit-api` | `cotato-recruit-refresh` |
| 기본 유효기간 | `JWT_ACCESS_TOKEN_TTL=15m` | `JWT_REFRESH_TOKEN_TTL=7d` |

발급자는 `JWT_ISSUER=cotato-recruit`가 기본값이다. 지정한 발급자와 해당 용도의 단일 대상만 허용한다. 시간 비교는 UTC 시계로 수행하며 유예 시간 없이 `iat <= 현재 시각 < exp`를 적용한다. `nbf`가 있으면 그 이전에 사용할 수 없다. 유효기간은 양의 정수 초이고 Access가 Refresh보다 짧아야 한다.

서명과 나머지 조건을 모두 통과하고 만료된 경우 `JwtVerificationException.Reason.EXPIRED`, 그 밖의 검증 실패는 `INVALID`이다. 원본 예외와 토큰은 오류에 포함하지 않는다.

## 후속 연동 경계

유효한 JWT도 로그아웃되거나 권한이 바뀐 회원의 것일 수 있다. 발급기에는 저장소 상태가 없다. 다음 Refresh 후보를 여러 번 만들어도 이전 토큰은 자동으로 폐기되지 않는다. 후속 단계에서는 [Redis](redis.md)의 현재 로그인과 세대·해시를 원자적으로 비교하고 교체에 성공했을 때만 후보를 전달해야 한다. 현재 회원 상태와 권한은 MySQL에서 별도로 확인한다.

`./gradlew test --tests '*Jwt*'`는 테스트용 키로 설정, 발급, 만료 경계와 잘못된 서명·클레임을 검사한다. 전체 회귀 검증은 Docker를 실행한 상태에서 `./gradlew clean build`로 수행한다.
