# Self-Hosted Runner + deploy.yml 배포 가이드

설정 파일은 레포 **루트**만 사용합니다.

- DB·Redis: [`docker-compose.yaml`](../docker-compose.yaml)
- 환경 변수: [`.env.example`](../.env.example) → EC2에서는 `~/finders/.env`

## 구조 (SSH 없음)

```text
[GitHub ubuntu-latest]  docker build & push → Docker Hub
                              ↓
[EC2 Self-Hosted Runner]  docker pull & run (같은 서버)
                              ↓
[ALB]  →  EC2:8080
```

## 1. Runner 확인

GitHub → **Settings → Actions → Runners** → `Idle`, labels: `self-hosted`, `linux`, `finders`

## 2. EC2 준비 (1회)

```bash
git clone <repository-url> ~/finders-repo   # 또는 팀이 정한 경로

mkdir -p ~/finders/uploads
cp ~/finders-repo/.env.example ~/finders/.env
nano ~/finders/.env   # EC2용 주석(SPRING_*, STORAGE_*) 해제·수정

cd ~/finders-repo
docker compose up -d    # finders-db, finders-redis
```

## 3. GitHub Secrets

`DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN` (SSH·EC2 IP secret 불필요)

## 4. 워크플로

| 파일 | 트리거 |
|------|--------|
| `ci.yml` | PR, `develop`, `feat/**` |
| `deploy.yml` | `main`, 수동 실행 |

## 5. 배포 후 확인

```bash
sudo docker ps
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/swagger-ui.html
```

## 6. 문제 해결

| 증상 | 조치 |
|------|------|
| Job queued | Runner `sudo ./svc.sh start` |
| env file not found | `~/finders/.env` 생성 |
| DB 연결 실패 | `docker compose ps`, `.env`의 `SPRING_DATASOURCE_URL` 확인 |
