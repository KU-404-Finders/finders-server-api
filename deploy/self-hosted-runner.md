# Self-Hosted Runner + deploy.yml 배포 가이드

## 이름 정리

| 항목 | 값 |
|------|-----|
| Docker Hub 이미지 | `<DOCKERHUB_USERNAME>/finders-server:latest` |
| EC2 앱 디렉터리 | `~/finders/` |
| Docker 컨테이너 이름 | `finders-server` |
| 환경 변수 파일 | `~/finders/.env` |

## EC2 디렉터리 구조 (권장)

레포를 **`~/finders`에 clone**하면 `.env`, `uploads`, `docker-compose.yaml`이 한곳에 모입니다.

```text
~/finders/
├── .env                 # deploy.yml 이 --env-file 로 사용
├── uploads/             # 업로드 파일 (컨테이너 /app/uploads 와 마운트)
├── docker-compose.yaml  # DB·Redis
├── Dockerfile
└── ...
```

## 1. Runner 확인

GitHub → **Settings → Actions → Runners** → `Idle`, labels: `self-hosted`, `linux`, `finders`

## 2. EC2 준비 (1회)

```bash
git clone <repository-url> ~/finders
mkdir -p ~/finders/uploads
cp ~/finders/.env.example ~/finders/.env
nano ~/finders/.env   # EC2용 SPRING_* 주석 해제·수정, STORAGE_LOCAL_PUBLIC_BASE_URL 설정

cd ~/finders
docker compose up -d
```

## 3. GitHub Secrets

`DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN`

## 4. 배포

- `main` merge → **CI/CD Pipeline** 자동 실행
- 또는 Actions → **CI/CD Pipeline** → Run workflow

## 5. 배포 후 확인

```bash
sudo docker ps --filter name=finders-server
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/swagger-ui.html
```

## 6. 문제 해결

| 증상 | 조치 |
|------|------|
| `env file not found` | `~/finders/.env` 존재 확인 |
| `pull finders-api` 실패 | 이미지 이름은 **finders-server** (finders-api 아님) |
| 예전 컨테이너 잔존 | `sudo docker rm -f finders-api finders-server` 후 재배포 |
