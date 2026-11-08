# AI 이미지 CI 빌드 시간 단축

대상 workflow는 `.github/workflows/publish-ai.yml`이며 `deploy.yml`이 `main` 푸시마다 호출한다.
이 문서는 왜 게시 단계가 약 6분 걸렸는지, 무엇을 바꿨는지, 운영 중 필요한 수동 조작은
무엇인지 정리한다. 모델·라이선스·배포 절차는 [`ai-home-rollout.md`](ai-home-rollout.md)를 따른다.

## 변경 전 소요 시간

Actions 로그 기준으로 `publish-ai` 한 번에 약 6분이 걸렸고, 그중 "모델 포함 이미지 빌드"
단계가 4분 32초였다. 파이썬 패키지 설치 레이어는 전부 `CACHED`였으므로 실제 시간은
다음 세 곳에 쓰였다.

| 원인 | 소요 | 설명 |
| --- | --- | --- |
| 불필요한 실행 | 전체 | `ai-service/`가 바뀌지 않은 푸시(Java·문서만 변경)에서도 매번 빌드·검증·업로드 |
| Actions 캐시 내보내기 | 약 2분 15초 | `cache-to: type=gha`가 2GB 넘는 모델 가중치 레이어를 매 실행마다 캐시로 업로드 |
| 이미지 반출·반입 | 약 1분 30초 | `load: true`로 BuildKit → tar → 로컬 Docker 적재 후 검증, 다시 `docker push` |

## 변경 내용

### 1. 소스가 같으면 게시를 건너뛰고 이전 digest를 재사용

`resolve` 잡이 이미지에 들어가는 파일의 Git 트리 해시(`ai-service/app`, `ai-service/scripts`,
`Dockerfile`, `requirements*.txt`, workflow 자신)로 **소스 키**를 만든다. 검증을 통과한 이미지는
`finders-ai-service:src-<소스 키>` 태그를 함께 받으므로, 같은 키의 태그가 GHCR에 있으면 그 digest를
그대로 출력하고 `publish` 잡은 실행되지 않는다. `deploy.yml`의 `deploy`·`release-summary` 잡은
이전과 똑같이 `needs.publish-ai.outputs.image`를 읽으며, 건너뛴 경우에도 값이 채워진다.

`git diff`로 직전 커밋과 비교하는 대신 내용 해시를 쓴 이유:

- 직전 실행이 실패했거나 force push·수동 실행이어도 "검증된 이미지가 현재 소스와 같은가"만 본다.
- `ai-service/README.md`나 `tests/`처럼 이미지에 들어가지 않는 파일만 바뀐 경우도 건너뛴다.
- 저장소 Actions 정책이 `actions/*`, `docker/*`만 허용해도 외부 액션 없이 동작한다.

### 2. 모델 베이스 이미지를 분리해 Actions 캐시 제거

`ai-service/Dockerfile`에 `models` 스테이지를 추가했다. 고정된 라이브러리(`dependencies`)와
사전학습 가중치(`/models`)만 담고 애플리케이션 코드는 없다. 이 스테이지는
`ghcr.io/ku-404-finders/finders-ai-models`로 게시되며, 태그는 `models` 스테이지 입력
(`Dockerfile`, `requirements*.txt`, `app/constants.py`, `scripts/bundle_models.py`,
`scripts/licenses/`)의 해시인 **모델 키**다. `publish` 잡은 같은 키의 태그가 있으면 빌드하지 않고,
없을 때만(처음 한 번, 또는 모델 revision·라이브러리 버전이 바뀐 뒤) 가중치를 내려받아 올린다.

애플리케이션 이미지는 `--build-arg APP_BASE=<모델 베이스@digest>`로 그 위에 `app/`과
`smoke_models.py`만 얹는다. 2GB 넘는 레이어는 이미 레지스트리에 있으므로 `cache-from`/`cache-to`를
모두 제거했고, 푸시 시에는 같은 레지스트리 안에서 레이어가 mount되어 새 레이어만 올라간다.

로컬 빌드는 바뀌지 않았다. `APP_BASE` 기본값이 로컬 `models` 스테이지라서
`docker build --target bundled ./ai-service`는 레지스트리 없이 전체 이미지를 만든다.
모델 없는 개발용 이미지는 `--build-arg APP_BASE=dependencies`로 만든다(이전 `runtime` 타깃 대체).

### 3. tar 반출·반입 대신 레지스트리 직접 푸시 후 pull 검증

빌드 결과를 `finders-ai-service:candidate-<commit>`로 바로 푸시하고, 레지스트리가 보고한 digest를
`docker pull`한 뒤 `--network none`으로 `smoke_models.py`를 돌린다. 통과한 digest에만
`docker buildx imagetools create`로 배포 태그를 붙인다(레지스트리 안에서 매니페스트만 추가,
재업로드 없음).

| 태그 | 의미 |
| --- | --- |
| `candidate-<commit>` | 검증 전 후보. 실패하면 이 태그로만 남고 배포 태그는 붙지 않는다 |
| `<commit>` | 검증 통과한 커밋별 태그 |
| `src-<소스 키>` | 재사용 조회용. 같은 소스로 다시 빌드하지 않게 한다 |
| `main` | 가장 최근에 검증을 통과한 이미지 |

배포는 전과 같이 태그가 아닌 `finders-ai-service@sha256:...` digest로만 이뤄진다.
빌더는 `docker` 드라이버(데몬 내장 BuildKit)를 쓴다. 빌드한 이미지가 데몬에 남아 있으므로 검증용
`docker pull`은 매니페스트 확인만 하고, 모델 베이스도 한 번만 내려받는다.

## 예상 소요 시간

| 경우 | 변경 전 | 변경 후(예상) |
| --- | --- | --- |
| `ai-service/` 변경 없는 푸시(대부분) | 약 6분 | 약 30초 (`resolve` 잡만 실행) |
| 애플리케이션 코드 변경, 모델 베이스 존재 | 약 6분 | 약 2분 30초~3분 (단위 테스트 약 1분, 베이스 pull 약 1분, 스모크 테스트 약 1분) |
| 모델 베이스 재빌드(모델·라이브러리 변경, 드묾) | 약 6분 | 약 8~10분 (가중치 다운로드 포함, 캐시 내보내기는 없음) |

실제 값은 첫 실행 이후 Actions 요약의 "AI image" 항목과 각 단계 시간으로 확인한다.

## 운영 시 참고

- **처음 머지 후 첫 실행**은 소스 키·모델 키 태그가 모두 없으므로 베이스까지 전부 빌드한다.
  이때 `finders-ai-models` 패키지가 `GITHUB_TOKEN`으로 새로 만들어지고 저장소에 연결된다
  (private). 권한 오류가 나면 `ai-home-rollout.md`의 패키지 권한 절차를 `finders-ai-models`에도 적용한다.
- **강제 재빌드**: `Actions → CI/CD Pipeline → Run workflow`에서 `rebuild_ai=true`, 또는
  `Publish offline AI image`를 직접 실행하며 `rebuild=true`를 준다. 베이스 OS 패키지까지
  새로 받으려면 `Publish offline AI image`에서 `rebuild_models=true`를 함께 켠다. 베이스를
  강제로 다시 만든 뒤에는 `rebuild=true`로 애플리케이션 이미지도 다시 만들어야 새 베이스 위에 올라간다.
- `python:3.12-slim-bookworm` 기반 이미지 갱신은 키에 반영되지 않는다. 보안 패치 반영은
  위 `rebuild_models=true` 실행으로 한다.
- `candidate-*` 태그는 자동 삭제하지 않는다. 쌓이면 조직 `Packages → finders-ai-service`에서 정리한다.
- 검증 통과 전에는 `main`·`<commit>`·`src-*` 태그가 바뀌지 않으므로, 스모크 테스트가 실패한 푸시의
  다음 푸시는 마지막으로 검증된 이미지를 재사용하지 않고(소스 키가 다름) 다시 빌드·검증한다.
