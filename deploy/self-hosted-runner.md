# 홈서버 Self-Hosted Runner + deploy.yml 배포 가이드

## 이름 정리

| 항목 | 값 |
|------|-----|
| 배포 이미지 | `ghcr.io/ku-404-finders/finders-server-api:<commit-sha>` |
| 홈서버 앱 디렉터리 | `/home/hyungyu/services/finders/` |
| Docker 컨테이너 이름 | `finders-server` |
| 운영 환경 변수 파일 | `/home/hyungyu/services/finders/.env` |
| 이미지 태그 파일 | `/home/hyungyu/services/finders/.deploy.env` (workflow 관리) |

## 홈서버 디렉터리 구조

배포 workflow가 Compose 파일을 복사합니다. `.env`와 `uploads`는 운영 데이터이므로 workflow가 덮어쓰지 않습니다.

```text
~/services/finders/
├── .env                 # 수동 관리하는 운영 비밀값
├── .deploy.env          # 배포할 GHCR commit SHA tag (workflow 관리)
├── uploads/             # 업로드 파일 (컨테이너 /app/uploads 와 마운트)
└── compose.yaml         # deploy.yml이 docker-compose.home.yml에서 복사
```

## 1. Runner 확인

GitHub → **Settings → Actions → Runners** → `Idle`, labels: `self-hosted`, `linux`, `finders`

## 2. 홈서버 준비 (1회)

```bash
mkdir -p /home/hyungyu/services/finders/uploads
cp .env.example /home/hyungyu/services/finders/.env
# .env의 POSTGRES_PASSWORD, JWT_SECRET, MAIL_* 값을 실제 운영값으로 교체
# FINDERS_CONTAINER_UID/GID에는 `id -u hyungyu`, `id -g hyungyu` 결과를 입력
```

`proxy` Docker network와 Traefik은 홈서버 인프라에서 이미 운영 중이어야 합니다. 이 서비스의 Compose는 8080, 5432, 6379 포트를 호스트에 publish하지 않습니다.

## 3. GitHub Actions 권한

`deploy.yml`은 `GITHUB_TOKEN`과 `packages: write` 권한으로 GHCR을 사용합니다. Docker Hub Secret은 필요하지 않습니다.

## 4. 배포

- `main` merge → **CI/CD Pipeline** 자동 실행
- 또는 Actions → **CI/CD Pipeline** → Run workflow

## 5. 배포 후 확인

```bash
cd /home/hyungyu/services/finders
docker compose --env-file .env --env-file .deploy.env ps
curl -fsS https://finders.hyungyu.dev/actuator/health
```

## 6. 문제 해결

| 증상 | 조치 |
|------|------|
| `env file not found` | `/home/hyungyu/services/finders/.env` 존재 확인 |
| GHCR pull 실패 | 패키지 접근 권한과 Runner의 GHCR login 단계 확인 |
| health check 실패 | `docker compose --env-file .env --env-file .deploy.env logs finders-server`로 앱·DB·Redis 연결 오류 확인 |
