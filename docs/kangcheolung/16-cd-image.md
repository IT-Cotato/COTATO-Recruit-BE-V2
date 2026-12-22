# CD 1/2: 이미지 빌드와 업로드 (이슈 #16 · PR #17)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-12-21, `develop` |
| 브랜치 | `chore/16-cd-image` |
| 커밋 | `f758fc0` workflow, `f90a50b` 게시와 `latest` 승격 분리 |
| 변경 | `.github/workflows/cd.yml` 1개, +100 |

## 배경

`develop` 에 머지된 코드를 서버가 받아 갈 수 있게, x86 Docker 이미지를 만들어 저장소(Artifact Registry)에 올린다.
서버에 반영하는 일은 [18-cd-deploy.md](18-cd-deploy.md) 에서 한다.

```text
develop 머지 → CI 성공 → [이 문서] 이미지 빌드·업로드 → 서버가 받아 감
```

## 구현 내용

### 실행 조건

- `workflow_run` 으로 `CI` 가 `develop` 에서 끝났을 때
- `conclusion == success` 이고 `event == push` 일 때만. fork 의 PR 이 `develop` 이라는 이름의 브랜치로 CI 를 돌려도 실행되지 않게 `push` 만 허용한다.
- CI 가 통과한 바로 그 커밋(`workflow_run.head_sha`)을 체크아웃한다.

### job 두 개

| job | 하는 일 | 동시 실행 |
|---|---|---|
| `push-image` | `linux/amd64` 이미지를 빌드해 **커밋 SHA 태그**로 올림 | 커밋 SHA 별로 묶음 |
| `promote-latest` | 그 커밋이 **지금 `develop` 의 끝일 때만** `latest` 를 옮김 | `cd-latest` 로 한 번에 하나 |

`latest` 는 이미지를 다시 빌드하지 않고 `docker buildx imagetools create` 로 태그만 옮긴다.

### GCP 로그인 (키 파일 없음)

```text
GitHub Actions ──OIDC 토큰──▶ Workload Identity (github-pool / github-provider)
                                  조건 확인 후
                              recruit-github-deploy 서비스 계정의 임시 토큰
```

AWS 의 GitHub OIDC + IAM Role 과 같은 방식이다. 저장해 두는 키가 없어 유출될 키도 없다.

GCP 에 미리 만든 것 (코드에는 없음):

- Security Token Service API 활성화
- Workload Identity 풀 `github-pool`, 공급자 `github-provider`
- 조건: `repository == IT-Cotato/COTATO-Recruit-BE-V2 && ref == refs/heads/develop`
- `recruit-github-deploy` 에 `workloadIdentityUser` 연결, 권한은 `recruit-images` 저장소 쓰기만

레포가 공개라서 **이 조건이 유일한 잠금**이다. 서비스 계정에는 서버 접속이나 DB 권한이 없다.

### 이미지 이름

```text
us-west1-docker.pkg.dev/cotato-recruit-v2-261129-4477/recruit-images/recruit-app:<커밋 SHA>
                                                                              :latest
```

## API 변경

없음.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| CI 와 별도 workflow | CI 는 PR 에서도 돈다. PR 에서 이미지가 올라가지 않게 한다 | CI 안의 다음 job |
| 태그 두 개 | SHA 는 되돌릴 버전을 알기 위해, `latest` 는 서버가 새 버전을 확인하기 위해 | `latest` 하나 |
| 빌드 캐시 없음 | 필요해지면 추가 | 캐시 사용 |

### 리뷰를 받고 고친 것

| 지적 | 문제 | 수정 |
|---|---|---|
| 대기 중인 실행이 취소됨 | `concurrency` 그룹은 대기 실행을 하나만 남긴다. A 게시 중 B 가 대기하다 C 가 오면 B 의 이미지가 안 올라간다 | 그룹을 커밋 SHA 별로 분리 |
| 옛 실행이 `latest` 를 덮음 | 이전 커밋의 CD 를 재실행하면 `latest` 가 과거로 돌아간다 | `latest` 갱신을 별도 job 으로 빼고 `develop` 끝인지 확인 |

## 검증

| 확인 | 결과 |
|---|---|
| `./gradlew cleanTest build` | 성공 |
| YAML 문법 | 통과 |
| 머지 뒤 첫 실행 | **실패** 후 재실행으로 성공 |
| 저장소 | 커밋 SHA 태그와 `latest` 가 같은 digest |

### 첫 실행이 실패한 이유

GCP 로그인은 정상이었다. Docker 빌드 안의 Gradle 이 Maven Central 에서 `429 Too Many Requests` 를 받았다.
GitHub 의 실행 서버는 IP 대역을 여럿이 나눠 써서 생길 수 있는 일시적인 문제이고, 같은 실행을 한 번 재실행해 성공했다.

`workflow_run` 은 기본 브랜치의 파일로만 실행돼서 PR 에서는 시험할 수 없다.

## 남은 이슈

- 429 가 자주 나면 빌드 캐시를 쓰거나, jar 를 러너에서 먼저 만들어 이미지에는 복사만 한다.
- 액션을 커밋 SHA 로 고정할지 검토.

closes #16
