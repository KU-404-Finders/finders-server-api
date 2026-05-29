# Self-Hosted Runner + deploy.yml 배포 가이드

## 구조 (SSH 없음)

```text
[GitHub ubuntu-latest]  docker build & push → Docker Hub
                              ↓
[EC2 Self-Hosted Runner]  docker pull & run (같은 서버, 로컬)
                              ↓
[ALB public]  →  EC2:8080 (finders-api 컨테이너)
```

Runner EC2와 앱 컨테이너가 **같은 인스턴스**일 때 `deploy.yml`의 CD job이 동작합니다.

## 1. Runner 등록 확인

GitHub → **Settings → Actions → Runners**

- 상태: **Idle**
- Labels: `self-hosted`, `linux`, `finders`

## 2. EC2 사전 준비 (1회)

```bash
# Docker
sudo apt-get update && sudo apt-get install -y docker.io curl
sudo usermod -aG docker $USER   # runner 사용자에도 동일 적용

# 앱 설정
mkdir -p ~/finders/uploads
cp /path/to/repo/deploy/ec2.env.example ~/finders/.env
nano ~/finders/.env

# DB·Redis (같은 EC2에서 compose 로 띄우는 경우)
cd ~/finders
# deploy/docker-compose.infra.yml 을 EC2에 복사 후:
docker compose -f docker-compose.infra.yml up -d
```

## 3. GitHub Secrets

| Secret | 설명 |
|--------|------|
| `DOCKERHUB_USERNAME` | Docker Hub ID |
| `DOCKERHUB_TOKEN` | Access Token |

SSH·EC2 IP 관련 secret은 **필요 없습니다.**

## 4. 워크플로

| 파일 | 트리거 | 역할 |
|------|--------|------|
| `ci.yml` | PR, `develop`, `feat/**` | 테스트 + bootJar |
| `deploy.yml` | `main` push, 수동 | 이미지 푸시 + EC2 배포 |

## 5. 배포 실행

- `main`에 merge → 자동 배포
- 또는 **Actions → CI/CD Pipeline → Run workflow**

## 6. 배포 후 확인

```bash
docker ps
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/swagger-ui.html
```

ALB Target Group health check도 확인하세요.

## 7. sudo docker 를 쓰는 경우

`deploy.yml`은 기본적으로 **sudo 없이** `docker`를 호출합니다.  
runner 서비스 계정이 `docker` 그룹에 없으면 실패할 수 있습니다.

```bash
sudo usermod -aG docker $(whoami)
cd ~/actions-runner && sudo ./svc.sh restart
```

꼭 `sudo docker`가 필요하면 `deploy.yml`의 `docker` 명령을 `sudo docker`로 통일하고, deploy job에 `docker login`을 스크립트 안에서 `sudo`로 실행하세요.

## 8. 문제 해결

| 증상 | 조치 |
|------|------|
| Job queued | Runner Offline → `sudo ./svc.sh start` |
| pull denied | Secrets·Docker Hub 로그인 확인 |
| env file not found | `~/finders/.env` 생성 |
| DB connection refused | infra compose 기동, `.env`의 JDBC/Redis 호스트 확인 |
