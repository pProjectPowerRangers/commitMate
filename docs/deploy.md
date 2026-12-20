# 배포 절차 (EC2 + Docker Compose)

> 작성 D(우주) · 2026-12-03 · 관련: D-1 [#22](https://github.com/pProjectPowerRangers/commitMate/issues/22), D-6 [#27](https://github.com/pProjectPowerRangers/commitMate/issues/27), D-7 [#43](https://github.com/pProjectPowerRangers/commitMate/issues/43)
> 시연 전 확인은 [demo-checklist.md](demo-checklist.md), 헬스체크 설계 이유는 [troubleshooting/mysql-healthcheck.md](troubleshooting/mysql-healthcheck.md)

EC2 한 대에서 `docker compose`로 MySQL, 백엔드 앱, Nginx, Certbot을 실행한다. EC2 내부의 `/actuator/health`와 Nginx를 경유한 공개 API(`/api/projects`)를 함께 확인한다. 외부에서는 HTTPS 도메인으로 접속한다. 모니터링은 [별도 Compose 스택](monitoring.md)으로 운영한다.

처음 한 번은 1장대로 서버를 손으로 만든다. 그 뒤로는 **main에 병합하면 GitHub Actions가 자동으로 배포한다** (2장). 서버에서 직접 `git pull`하는 방법은 비상용이다.

> 현재는 EC2에 **탄력적 IP(Elastic IP)를 연결하여 인스턴스를 중지 → 시작해도 공인 IP가 유지된다.** 탄력적 IP를 변경하거나 연결이 해제되어 주소가 달라진 예외 상황에서만 [5. IP가 바뀌었을 때](#5-ip가-바뀌었을-때)의 절차를 참고한다. 5장은 실제 주소가 변경된 경우의 복구 절차다.

## 0. 구성 한눈에

```
 GitHub Actions: main CI 통과 → Deploy 워크플로
   build: 러너가 app·nginx 이미지 빌드 → GHCR(ghcr.io)에 커밋 SHA 태그로 push
   deploy: SSH(22) → EC2에서 scripts/deploy.sh → 이미지 받아서 교체 (서버는 빌드하지 않는다)

 브라우저 (서비스 · API · Swagger)
        │  https://<도메인> :443 (HTTP :80 → HTTPS)
        ▼
┌─ EC2 (Ubuntu 24.04, 탄력적 IP) ───────────────────────┐
│  보안 그룹: 22(SSH, 키 인증) · 80(HTTP) · 443(HTTPS)   │
│  docker compose (restart: unless-stopped)             │
│  nginx ── / → React 정적 파일                         │
│    └─ /api, Swagger → app:8080 ──TCP──▶ mysql:3306    │
│        certbot ↔ nginx (인증서·검증 파일 볼륨 공유)     │
│  호스트 127.0.0.1:8080(app)·3307(mysql)만 내부 공개  │
│  mysql-data 볼륨 · .env (비밀값, git에 안 올라감)      │
└───────────────────────────────────────────────────────┘
```

| 항목 | 값 | 비고 |
|---|---|---|
| 외부 접속 | Nginx `80` / `443` | HTTP는 인증서 발급 및 HTTPS 리다이렉트, 서비스는 HTTPS |
| 앱 포트 | 호스트 `127.0.0.1:8080` → 컨테이너 8080 | 외부 직접 접속 금지, 앱 헬스체크는 EC2 내부에서 실행 |
| MySQL 포트 | 호스트 `127.0.0.1:3307` → 컨테이너 3306 | 서버 안에서만 접속된다. 보안 그룹에서도 열지 않는다 |
| 앱 프로필 | `prod` | DB 접속 정보는 환경 변수로 받음 (`application-prod.yml`) |
| 비밀값 | 서버의 `.env` | `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD`, `JWT_SECRET`, `SEED_PASSWORD` |
| 배포 시크릿 | GitHub Actions 시크릿 | `EC2_HOST`, `EC2_SSH_KEY`, `EC2_HOST_KEY` ([1-9](#1-9-자동-배포-연결-처음-한-번)) |
| 업데이트 배포 | main 병합 → CI 통과 → 자동 | `.github/workflows/deploy.yml` + `scripts/deploy.sh` ([2장](#2-업데이트-배포)) |
| 이미지 | `ghcr.io/pprojectpowerrangers/commitmate-app`, `commitmate-nginx` | 태그는 커밋 SHA. Actions가 빌드해 올리고 서버는 받기만 한다 |
| 서버 시간대 | app·mysql 컨테이너 `Asia/Seoul` (compose의 `TZ`) | EC2 호스트는 UTC 그대로지만 컨테이너 안의 JVM·MySQL·로그 시각은 한국 시간이다. `Clock` 없이 `LocalDate.now()`를 쓰는 곳(예: 목록 마감일 필터)도 한국 날짜로 계산된다 ([#88](https://github.com/pProjectPowerRangers/commitMate/issues/88)) |
| 기동 순서 | mysql이 healthy가 된 뒤 app | 헬스체크: TCP + 앱 계정 + `SELECT 1` |
| 재부팅 | 앱 스택 컨테이너 자동 복구 | Docker 자동 시작(`systemctl enable docker`) + `restart: unless-stopped` |

## 1. 처음 배포

### 1-1. EC2 인스턴스 만들기 (AWS 콘솔)

| 항목 | 값 | 이유 |
|---|---|---|
| 리전 | 서울 `ap-northeast-2` | |
| AMI | Ubuntu Server 24.04 LTS | `docker.io` 패키지로 바로 설치 |
| 인스턴스 유형 | t3.small (메모리 2GB) 이상 | MySQL + Spring + Nginx를 함께 돌린다. 업데이트 배포는 Actions가 빌드하지만, 처음 한 번(1-7)은 서버에서 빌드한다. 1GB는 그때 메모리 부족 위험 |
| 키 페어 | 새로 만들고 `.pem` 보관 | 잃어버리면 접속 불가 |
| 스토리지 | 20GB gp3 | Docker 이미지 + DB 데이터 |
| 공인 IPv4 | 탄력적 IP 할당 후 인스턴스에 연결 | 중지 → 시작해도 같은 주소를 사용. 초기 접속에 자동 할당 IP를 쓸 수 있으나 EIP 연결 후에는 그 주소를 사용한다 |

### 1-2. 보안 그룹 (인바운드)

| 포트 | 소스 | 용도 |
|---|---|---|
| 22 | 0.0.0.0/0 | SSH. 자동 배포는 GitHub Actions 러너가 접속하는데 러너 IP가 매번 바뀌어서 특정 IP로 막을 수 없다 |
| 80 | 0.0.0.0/0 | HTTP 인증서 발급·갱신 확인, HTTPS 리다이렉트 |
| 443 | 0.0.0.0/0 | HTTPS 서비스 |

8080(백엔드), 3307(MySQL), 3000(Grafana), 9090(Prometheus)은 외부에 열지 않는다.

22를 열어 두는 대신 **키 인증만** 받는다. Ubuntu AMI는 기본으로 비밀번호 로그인이 꺼져 있다. 접속한 뒤 한 번 확인한다:

```bash
sudo sshd -T | grep -i '^passwordauthentication'   # passwordauthentication no 여야 한다
```

### 1-3. 접속

공인 IP(현재는 탄력적 IP)는 콘솔의 인스턴스 상세 → **퍼블릭 IPv4 주소**에서 확인한다.

```powershell
ssh -i "C:\경로\commitmate-key.pem" ubuntu@<공인 IP>
```

Windows에서 `.pem` 권한 오류가 나면 파일 속성 → 보안에서 본인 계정만 읽기로 바꾼다.

### 1-4. Docker 설치

```bash
sudo apt update && sudo apt install -y docker.io docker-compose-v2 git
sudo systemctl enable --now docker   # 부팅 때 Docker 자동 시작 (재시작 정책이 동작하려면 필수)
sudo usermod -aG docker ubuntu       # sudo 없이 docker 사용
exit                                 # 그룹 적용을 위해 다시 접속
```

다시 접속한 뒤 `docker compose version`이 나오면 성공.

### 1-5. 스왑 2GB (첫 빌드·메모리 부족 대비)

```bash
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
free -h   # Swap 2.0Gi 확인
```

### 1-6. 코드 받기와 `.env`

```bash
git clone https://github.com/pProjectPowerRangers/commitMate.git
cd commitMate

cat > .env <<EOF
MYSQL_PASSWORD=$(openssl rand -hex 16)
MYSQL_ROOT_PASSWORD=$(openssl rand -hex 16)
JWT_SECRET=$(openssl rand -base64 48)
SEED_PASSWORD=$(openssl rand -hex 12)
DOMAIN=<DuckDNS_도메인>
EOF
chmod 600 .env
```

- 위 `DOMAIN=<DuckDNS_도메인>`은 예시다. 실제 도메인으로 바꾸고, `CERTBOT_EMAIL`(선택), 토스 테스트 키 등은 `.env.example`과 [HTTPS 배포](deploy-https.md)를 참고한다. 기존 서버에서는 이 `.env` 생성 명령으로 기존 비밀값을 덮어쓰지 않는다
- 비밀번호는 서버에서 랜덤으로 만들어 채팅·문서에 옮기지 않는다
- **DB가 만들어진 뒤에는 `.env`만 바꾸지 않는다.** MySQL은 처음 초기화할 때의 비밀번호를 기억해서 앱이 접속하지 못한다. 바꾸는 방법은 [부록 A](#부록-a-db-비밀번호-바꾸기)
- `SEED_PASSWORD`는 시드 계정(`leader01@seed.commitmate.dev` 등) 비밀번호다. 저장소가 공개라 로컬 기본값(`seed1234!`)을 서버에서 쓰지 않는다. 시연할 때는 서버에서 `grep '^SEED_PASSWORD=' .env`로 확인한다
  - **첫 배포 전에 넣는다.** 시드는 계정이 없을 때 한 번만 들어가서 나중에 값을 바꿔도 이미 만든 계정의 비밀번호는 바뀌지 않는다. 값이 없으면 기본값이 아니라 **빈 비밀번호**로 만들어진다
- `JWT_SECRET`은 Access Token 서명 키다 (32바이트 이상, 없으면 앱이 시작하지 않는다). **유출되면 바로 바꾼다.** Refresh Token은 이 키와 상관없는 DB의 랜덤 값이라(#80), 바꿔도 발급된 Access Token(30분)만 무효가 되고 화면이 자동으로 재발급받는다 (`.env` 값을 바꾼 뒤 `docker compose up -d app`)

### 1-7. 실행과 확인

```bash
docker compose up -d --build
docker compose ps            # mysql: Up (healthy), app·nginx·certbot: Up
docker compose logs -f app   # "Started BackendApplication" 확인 후 Ctrl+C
curl -i http://localhost:8080/actuator/health
```

첫 빌드는 Gradle 의존성을 받느라 몇 분 걸린다. EC2 내부의 헬스체크가 `200`과 `{"status":"UP"}`를 반환하는지 확인한다. 최초 서버에서는 [HTTPS 인증서 발급](deploy-https.md#4-첫-배포와-인증서-발급)을 진행한 뒤, 내 PC에서 확인한다:

```powershell
curl.exe -I https://<도메인>/
curl.exe -i https://<도메인>/api/projects
```

두 요청이 `200`이면 화면과 공개 API에 접근할 수 있다. **공인 IP는 팀 채널에만 공유한다** (레포는 공개).

### 1-8. 재부팅 확인

```bash
sudo reboot
# 1~2분 뒤 다시 접속
cd ~/commitMate && docker compose ps   # 앱 스택 컨테이너가 모두 다시 떠 있어야 함
```

### 1-9. 자동 배포 연결 (처음 한 번)

GitHub Actions가 서버에 들어올 수 있게 시크릿 3개를 등록한다.

| 시크릿 | 값 | 바뀌는 때 |
|---|---|---|
| `EC2_HOST` | 서버 탄력적 IP | 실제 공인 IP가 바뀔 때만 수정. 인스턴스 중지 → 시작 시에는 수정할 필요 없음 |
| `EC2_SSH_KEY` | 배포 전용 개인 키 (사람이 쓰는 `.pem`과 분리) | 키가 유출됐을 때만 |
| `EC2_HOST_KEY` | 서버 호스트 키 `ssh-ed25519 AAAA...` (가짜 서버 접속 방지) | 인스턴스를 새로 만들 때만. IP가 바뀌어도 그대로 |

**1. 배포 키 만들기 (서버에서)**

```bash
ssh-keygen -t ed25519 -N "" -C github-actions-deploy -f ~/deploy_key
echo "restrict $(cat ~/deploy_key.pub)" >> ~/.ssh/authorized_keys   # 포워딩·터미널 없이 명령 실행만 허용
cat ~/deploy_key      # 전체(-----BEGIN ~ END----- 줄 포함)를 EC2_SSH_KEY에 붙여넣는다
```

붙여넣은 뒤 서버의 키 파일은 지운다 (공개 키는 `authorized_keys`에 들어갔다):

```bash
rm ~/deploy_key ~/deploy_key.pub
```

**2. 호스트 키 확인 (서버에서)**

```bash
cut -d' ' -f1,2 /etc/ssh/ssh_host_ed25519_key.pub   # 출력 한 줄을 EC2_HOST_KEY에 붙여넣는다
```

**3. 시크릿 등록 (GitHub)**

레포 Settings → Secrets and variables → Actions → New repository secret에서 세 개를 등록한다. 레포 관리자만 할 수 있다.

**4. 토스 클라이언트 키 변수 등록 (GitHub)**

nginx 이미지는 Actions가 빌드하므로, 프론트에 들어갈 토스 테스트 클라이언트 키(`test_ck_`)를 저장소 **변수**로 넣는다. 레포 Settings → Secrets and variables → Actions → **Variables** 탭 → New repository variable → 이름 `TOSS_CLIENT_KEY`.

- 브라우저에 그대로 보이는 공개 키라 시크릿이 아닌 변수로 둔다. 시크릿 키(`test_sk_`)는 여기에 넣지 않는다 (서버 `.env`의 `TOSS_SECRET_KEY`)
- 비어 있으면 상단 노출 결제 버튼이 꺼진 채로 배포되고, Deploy의 build 로그에 경고가 뜬다
- **Secrets에 등록했는데도 경고가 뜨면** [Actions → Variables](https://github.com/pProjectPowerRangers/commitMate/settings/variables/actions)에 같은 이름으로 공개 테스트 클라이언트 키를 등록한다. `deploy.yml`은 `vars.TOSS_CLIENT_KEY`를 읽으며 `secrets.TOSS_CLIENT_KEY`는 참조하지 않는다. Vite가 빌드할 때 값을 포함하므로 Deploy를 main에서 새로 실행해 nginx 이미지를 다시 빌드·배포한다. 경고가 사라졌는지와 결제 버튼 상태를 확인한다.
- 예전에는 서버 `.env`의 `TOSS_CLIENT_KEY`로 서버에서 빌드했다. 이제 서버 값은 로컬 빌드(1-7)에만 쓰인다

**5. 이미지 저장소(GHCR) 확인**

따로 만들 것은 없다. 첫 배포 때 build job이 `GITHUB_TOKEN`으로 패키지를 만들고 이 저장소에 연결한다. 서버는 배포할 때마다 deploy job의 일회용 토큰으로 로그인해 받고, 끝나면 로그아웃한다 (서버에 오래 쓰는 토큰을 두지 않는다).

- 조직 설정에서 Actions의 패키지 생성이 막혀 있으면 build job이 `denied`로 실패한다. 조직 관리자가 Settings → Packages에서 허용한다
- 패키지는 조직 페이지 → Packages에서 보인다

**6. 확인**

Actions 탭 → Deploy → Run workflow → Branch `main` → Run workflow. 초록불이 뜨고 실행 요약에 "배포 완료"와 걸린 시간이 나오면 연결된 것이다. 걸린 시간은 [9번](#9-실제-배포-기록)에 옮긴다.

## 2. 업데이트 배포

### 2-1. 자동 배포 (기본)

main에 PR이 병합되면 자동으로 EC2에 배포되며, 수동 작업은 필요하지 않다.

1. main push로 CI(`ci.yml`)가 돈다. **CI가 실패하면 배포하지 않는다**
2. CI가 성공하면 Deploy 워크플로(`deploy.yml`)의 **build job**이 app·nginx 이미지를 만들어 GHCR에 `<커밋 SHA>` 태그로 올린다. 레이어 캐시를 써서 의존성이 그대로면 Gradle·npm 설치를 건너뛴다
3. **deploy job**이 SSH로 서버에 접속해 GHCR에 로그인한 뒤 `scripts/deploy.sh <커밋>`을 실행한다
4. `deploy.sh`는 검사한 뒤([2-3](#2-3-배포가-멈췄을-때)), 대상 커밋의 app·nginx 이미지를 `docker pull`로 먼저 확보한다. 성공하면 해당 커밋으로 fast-forward하고 컨테이너를 교체한다(`docker compose up -d --no-build`). **서버에서는 빌드하지 않는다**
5. EC2 내부의 `/actuator/health`와 Nginx 경유 공개 API(`/api/projects`)가 모두 `200`이 될 때까지 최대 3분 기다린다. 인증서가 있으면 HTTPS 인증서도 검증한다. 통과하면 배포 성공을 기록하고, 이미지는 지금 것과 직전 성공한 것만 남기고 정리한다
6. Actions 실행 요약에 배포한 커밋과 걸린 시간(SSH 접속 ~ 헬스체크 통과)이 남는다. 이미지 빌드 시간은 build job의 실행 시간으로 본다

- 결과는 Actions 탭 → Deploy에서 확인한다. 실패하면 빨간불과 함께 로그에 원인 줄(`Caused by:`)이 나온다
- **헬스체크가 실패해도 이전 버전으로 자동으로 되돌리지 않는다.** 서비스가 깨졌으면 로그 마지막 줄의 롤백 명령을 서버에서 실행한다 ([3. 롤백](#3-롤백))
- 이미지를 받지 못하면 컨테이너를 바꾸지 않고 멈춘다. 서버 커밋도 보통 그대로지만, 수동 롤백 직후에는 작업 트리가 main으로 돌아간 채 멈출 수 있다 ([3-1](#3-1-롤백이-해결하지-못하는-경우)의 4번). 같은 커밋을 다시 배포할 때도 서버에 남은 이미지로 넘어가지 않고 GHCR에서 다시 받는다
- 배포는 한 번에 하나씩 한다. 진행 중인 배포는 끊지 않고, 병합이 연달아 오면 뒤의 배포가 기다린다. 기다리는 배포는 하나만 남으므로 그 사이 병합은 가장 최근 배포가 대신하고, Actions에는 취소(cancelled)로 보인다
- CI가 늦게 끝난 예전 커밋의 배포가 뒤늦게 오면 예전 커밋으로 되돌리지 않는다. 더 새 커밋이 헬스체크까지 통과해 있으면 "배포 건너뜀"으로 끝나고, 그 배포가 실패한 상태면 빨간불로 멈춘다 ([2-3](#2-3-배포가-멈췄을-때))
- DB 데이터(볼륨)는 그대로 유지된다. 배포 중 앱이 수십 초 정도 내려간다. (무중단 아님)
- 시간대를 UTC → Asia/Seoul로 바꾸는 배포([#88](https://github.com/pProjectPowerRangers/commitMate/issues/88))에서는 그 전에 발급된 **Refresh Token의 만료 판정이 모두 9시간 앞당겨진다.** 만료 시각이 UTC 기준으로 저장돼 있는데 비교하는 현재 시각만 9시간 앞서기 때문이다. 남은 기간이 9시간 이하인 토큰은 배포 직후 바로 만료된다. 조기 만료 전에 재발급에 성공한 토큰은 한국 시간 기준으로 갱신되어 그 뒤로는 어긋나지 않는다. 만료된 사용자는 재발급이 실패해 로그인 화면으로 가므로 **한 번 다시 로그인하면 된다** (Access Token은 영향 없음). DB 값을 고치지는 않는다
- 새 환경 변수가 필요한 변경이면 **병합 전에** 서버 `.env`에 먼저 추가한다. 예: `JWT_SECRET`이 없는 서버(#68 이전에 만든 서버)는
  ```bash
  echo "JWT_SECRET=$(openssl rand -base64 48)" >> .env
  ```
  시드 비밀번호(`SEED_PASSWORD`)도 이 변경이 병합되기 전에 같은 방법으로 넣는다. **시드 계정이 이미 만들어진 서버에서는 효과가 없다** ([1-6](#1-6-코드-받기와-env)). #84는 compose가 이 값을 넘기기 전에 배포되어서(2026-12-11), 그때 만들어진 시드 계정은 로컬 기본값(`seed1234!`) 그대로다
  ```bash
  echo "SEED_PASSWORD=$(openssl rand -hex 12)" >> .env
  ```

### 2-2. 다시 배포하기 (Run workflow)

Actions 탭 → Deploy → Run workflow → Branch `main` → Run workflow. main의 최신 커밋을 배포한다.

- 쓰는 때: 배포 실패 원인을 서버에서 정리한 뒤, IP를 바꾸느라 배포가 실패했던 뒤, 자동 배포 연결을 처음 확인할 때
- main이 아닌 브랜치를 고르면 배포하지 않고 건너뛴다
- **Run workflow는 CI 결과를 확인하지 않는다.** 누르기 전에 Actions → CI에서 main 최신 커밋이 초록불인지 본다
  - 실패했으면 누르지 않는다 (고친 PR이 병합되면 자동 배포된다)
  - 아직 도는 중이면 기다린다. 성공하면 자동 배포가 따라오므로 누를 필요가 없다

### 2-3. 배포가 멈췄을 때

`deploy.sh`는 위험한 상태면 컨테이너 교체 전에 멈추고 Actions에 빨간불을 띄운다. 로그의 메시지로 찾는다.

| 메시지 | 원인 | 조치 |
|---|---|---|
| 서버 작업 트리에 커밋되지 않은 변경이 있습니다 | 누군가 서버에서 파일을 직접 고쳤다 | 아래 "서버에서 파일을 고치지 않는다" |
| 서버 .env에 JWT_SECRET이 없습니다 | `.env`에 키가 없다 | [2-1](#2-1-자동-배포-기본)의 `echo` 명령으로 추가 → Run workflow |
| docker-compose.yml이 JWT_SECRET을 앱에 넘기지 않습니다 | 배포하려는 커밋이 #74 병합 전 것이다 | 최신 main을 Run workflow |
| 서버는 더 새 커밋에 있지만 배포 성공 기록이 없습니다 | 최신 커밋 배포가 실패한 상태에서 예전 커밋 배포가 왔다 | 최신 배포의 실패 원인을 고친 뒤 Run workflow |
| 이미지를 받지 못했습니다 | build job이 실패했거나, 서버 GHCR 로그인이 실패했다 | Actions에서 build job 결과 확인. 성공했으면 Run workflow로 다시 배포 |
| `docker-compose.yml에 IMAGE_TAG를 쓰는 이미지가 없습니다` | GHCR 전환 전 커밋을 배포하려 했다 | 최신 main을 Run workflow |
| build job이 `denied` | 조직 설정에서 Actions의 패키지 생성이 막혀 있다 | [1-9](#1-9-자동-배포-연결-처음-한-번)의 5번 |
| 헬스체크 실패 | 앱이 3분 안에 뜨지 않았다 | 로그의 원인 줄 확인, [6번](#6-막혔을-때). 서비스가 깨졌으면 로그에 찍힌 `deploy.sh --rollback` 명령 ([3. 롤백](#3-롤백)) |
| `Connection timed out` | 인스턴스 중지, SSH 접근 불가 또는 실제 공인 IP 변경 | 인스턴스 실행 상태·보안 그룹 22번·탄력적 IP 연결 확인. 주소가 바뀐 경우에만 [5번](#5-ip가-바뀌었을-때)대로 `EC2_HOST` 수정 → Run workflow |
| `Permission denied (publickey)` | `EC2_SSH_KEY`가 틀렸거나 `authorized_keys`에서 빠졌다 | [1-9](#1-9-자동-배포-연결-처음-한-번)의 1번 다시 |
| `Host key verification failed` | 인스턴스를 새로 만들어 호스트 키가 바뀌었다 (IP만 바뀐 경우에는 생기지 않는다) | 새 서버가 맞는지 확인하고 `EC2_HOST_KEY` 갱신 |

**서버에서 파일을 고치지 않는다.** 서버에서 직접 고친 파일이 남아 있으면 CI를 거치지 않은 코드가 이미지에 들어가므로, 자동 배포는 이후 모든 배포를 멈춘다. `.env`는 git이 무시하는 파일이라 괜찮다. 멈췄다면:

```bash
cd ~/commitMate
git status --short   # 무엇이 바뀌었는지
git diff             # 남길 내용이면 내 PC에서 PR로 옮긴다
git restore .        # PR로 옮긴 뒤 서버의 수정을 버린다 (새로 만든 파일은 rm으로 지운다)
```

그다음 Run workflow로 다시 배포한다.

### 2-4. 수동 업데이트 (비상용)

GitHub Actions의 deploy job을 쓸 수 없을 때만 쓴다 (SSH 시크릿 문제를 당장 고칠 수 없을 때). 자동 배포와 같은 스크립트를 서버에서 직접 실행하면 같은 검사와 헬스체크를 거친다. **그 커밋의 이미지가 GHCR에 있어야 한다** (build job은 성공했어야 한다):

```bash
cd ~/commitMate
# GHCR 로그인: GitHub에서 read:packages 권한만 준 토큰(classic PAT, 짧은 만료)을 만들어 붙여넣는다
docker login ghcr.io -u <GitHub 아이디>
bash scripts/deploy.sh origin/main   # 스크립트가 main을 받아 온 뒤 최신 커밋으로 배포
docker logout ghcr.io                # 토큰을 서버에 남기지 않는다
```

Actions 전체가 멈췄거나 이미지가 없으면 예전 방식(서버에서 빌드)으로 올린다. 검사를 건너뛰고 느리므로 마지막 수단이다:

```bash
cd ~/commitMate
git switch main && git pull --ff-only
docker compose up -d --build
docker compose ps
curl -s http://localhost:8080/actuator/health
```

이 방식은 배포 성공 기록을 남기지 않는다. Actions가 돌아오면 Run workflow로 한 번 다시 배포해 기록을 맞춘다.

## 3. 롤백

새 버전이 안 뜨거나 핵심 흐름이 깨졌을 때, 직전 정상 커밋으로 되돌린다.

**기본은 main에서 되돌리기다.** 문제 커밋을 `git revert`하는 PR을 올려 병합하면 CI를 거쳐 자동 배포된다. 시간이 걸리므로, 그동안 서비스를 바로 살려야 하면 서버에서 직접 되돌린다.

**배포 스크립트로 되돌리기 (기본).** 서버에는 지금 이미지와 직전 성공 이미지가 남아 있어서 빌드·다운로드 없이 바로 바꿀 수 있다. 자동 배포가 헬스체크에서 실패하면 Actions 로그 마지막에 이 명령이 직전 성공 커밋과 함께 찍힌다:

```bash
cd ~/commitMate
bash scripts/deploy.sh --rollback <되돌릴 커밋 전체 SHA>
```

- 그 커밋의 compose 파일(`git switch --detach`)과 이미지로 바꾸고, 자동 배포와 같은 헬스체크를 한다
- 통과하면 **배포 성공 기록과 `:deployed` 태그도 그 커밋으로 바꾼다.** 그래서 나중에 `IMAGE_TAG` 없이 `docker compose up -d`를 해도 문제 버전으로 돌아가지 않는다
- 이미지는 서버에 있으면 그대로 쓰고, 없으면 GHCR에서 받는다. 받아야 하면 먼저 [2-4](#2-4-수동-업데이트-비상용)처럼 `docker login ghcr.io` 한다. 이미지를 확보하지 못하면 아무것도 바꾸지 않고 멈춘다
- 남아 있는 커밋 확인: `docker image ls 'ghcr.io/pprojectpowerrangers/commitmate-app'` (태그 = 커밋 SHA), 직전 성공 커밋은 `cat .git/commitmate-deployed-sha`
- 로컬 검증 (2026-12-16): 격리된 Docker 안에 가짜 서버·레지스트리를 만들어 정상 배포 → 헬스체크 실패 배포 → 롤백 → `IMAGE_TAG` 없이 `docker compose up -d` → 다음 배포를 돌렸다. 롤백 뒤 compose가 문제 이미지가 아닌 되돌린 이미지로 뜨고, 다음 배포에서 문제 이미지가 정리되는 것을 확인했다

**GHCR 전환 전 커밋으로 되돌리기.** 이미지가 없으므로 스크립트가 멈춘다. 서버에서 빌드해서 올린다 (느림, 배포 성공 기록을 남기지 않음):

```bash
git switch --detach <커밋>
docker compose up -d --build
curl -s http://localhost:8080/actuator/health
```

- **`docker compose down -v`는 쓰지 않는다.** `-v`는 DB 데이터까지 지운다
- 되돌린 상태는 다음 자동 배포가 덮어쓴다. 고친 PR(또는 revert PR)이 병합되면 `deploy.sh`가 main으로 돌아가 그 커밋을 배포하므로 따로 돌려놓을 필요는 없다
- 되돌린 동안 **Run workflow를 누르지 않는다.** main 최신 커밋, 즉 문제 커밋이 다시 배포된다
- JPA `ddl-auto: update`라서 새 버전이 추가한 컬럼·테이블은 롤백해도 DB에 남는다 (옛 코드는 무시하므로 대부분 문제없음)

### 3-1. 롤백이 해결하지 못하는 경우

`deploy.sh --rollback`이 모든 상황을 처리하지는 않는다. 아래는 **지금 버전이 자동으로 해결하지 못하는** 경우와 손으로 정리하는 방법이다. 헬스체크 실패 시 자동 롤백도 없다 (후속 PR 후보).

| # | 상황 | 무슨 일이 생기나 | 손으로 해결 |
|---|---|---|---|
| 1 | **GHCR 전환 후 첫 배포가 실패** | 직전 성공 커밋이 전환 전 커밋이라 GHCR 이미지가 없다. 실패 로그가 `--rollback <직전 커밋>`을 안내하지만, 실행하면 "GHCR 배포 전환 전 커밋" 메시지로 멈춘다 | 아래 [A](#a-서버에서-빌드해서-되돌리기)처럼 서버에서 빌드해서 되돌린다 |
| 2 | **서버에서 GitHub에 접속할 수 없음** | 스크립트가 처음에 `git fetch`를 하므로, 이미지가 서버에 있어도 롤백이 시작 전에 멈춘다 | 아래 [B](#b-github-없이-되돌리기)처럼 스크립트 없이 되돌린다 |
| 3 | **`:deployed` 태그 갱신 실패** | 성공 처리 중 `docker tag` 실패는 배포를 실패로 만들지 않으려고 무시한다. 드물게 배포 성공 기록과 `:deployed`가 가리키는 이미지가 달라진다. 그 상태에서 `IMAGE_TAG` 없이 `docker compose up -d`를 하면 다른 버전이 뜰 수 있다 | 아래 [C](#c-기록과-deployed-태그-맞추기)로 확인하고 맞춘다 |
| 4 | **수동 롤백 직후 다음 배포에서 이미지 받기 실패** | 롤백 상태(분리된 HEAD)에서 배포가 오면 스크립트가 먼저 main으로 전환한 뒤 이미지를 받는다. 받기가 실패하면 컨테이너는 롤백한 버전 그대로지만, **작업 트리(compose 파일)는 main 최신 커밋**에 있다 | 아래 [D](#d-작업-트리를-실행-중인-버전으로-맞추기)로 작업 트리를 실행 중인 버전에 맞춘다 |

모든 명령은 서버의 `~/commitMate`에서 실행한다. `<SHA>`는 커밋 **전체** SHA다.

#### A. 서버에서 빌드해서 되돌리기

GHCR 이미지가 없는 커밋(전환 전 커밋)으로 되돌릴 때. 느리고(서버 빌드), 메모리를 많이 쓴다.

```bash
git switch --detach <SHA>
docker compose up -d --build
curl -s http://localhost:8080/actuator/health
```

전환 전 커밋의 compose 파일은 GHCR 이미지를 쓰지 않아서 서버에서 빌드한 이미지로 뜬다 (`:deployed` 태그와 상관없다). 배포 성공 기록은 바꾸지 않는다 (첫 GHCR 배포가 실패한 경우 기록이 이미 이 커밋이다). 원인을 고친 PR이 병합되면 다음 자동 배포가 GHCR 방식으로 덮어쓴다.

#### B. GitHub 없이 되돌리기

이미지가 서버에 남아 있을 때만 된다 (`docker image ls 'ghcr.io/pprojectpowerrangers/commitmate-app'`로 태그 확인). 스크립트의 검사·HTTPS 확인을 건너뛰므로 브라우저로 사이트도 직접 확인한다.

```bash
SHA=<SHA>
git switch --detach "$SHA"
IMAGE_TAG="$SHA" docker compose up -d --no-build
curl -s http://localhost:8080/actuator/health          # {"status":"UP"}

# 통과하면 기록과 :deployed 태그를 맞춘다 (C와 같다)
echo "$SHA" > .git/commitmate-deployed-sha
for s in app nginx; do
  docker tag "ghcr.io/pprojectpowerrangers/commitmate-$s:$SHA" "ghcr.io/pprojectpowerrangers/commitmate-$s:deployed"
done
```

#### C. 기록과 `:deployed` 태그 맞추기

배포·롤백 로그에 `docker tag` 에러가 보였거나, 확인해서 두 값이 다를 때.

```bash
SHA=$(cat .git/commitmate-deployed-sha)
for s in app nginx; do
  echo "$s: deployed=$(docker image inspect -f '{{.Id}}' ghcr.io/pprojectpowerrangers/commitmate-$s:deployed) 기록=$(docker image inspect -f '{{.Id}}' ghcr.io/pprojectpowerrangers/commitmate-$s:$SHA)"
done
# 다르면 기록 쪽으로 맞춘다
for s in app nginx; do
  docker tag "ghcr.io/pprojectpowerrangers/commitmate-$s:$SHA" "ghcr.io/pprojectpowerrangers/commitmate-$s:deployed"
done
```

#### D. 작업 트리를 실행 중인 버전으로 맞추기

배포가 "이미지를 받지 못했습니다"로 실패했는데 서버 커밋(`git log --oneline -1`)과 배포 성공 기록(`cat .git/commitmate-deployed-sha`)이 다를 때.

```bash
git switch --detach "$(cat .git/commitmate-deployed-sha)"
docker compose ps        # 컨테이너는 그대로 떠 있어야 한다
```

그다음 이미지 받기 실패 원인(build job, GHCR 로그인)을 고치고 Run workflow로 다시 배포한다. 정리하지 않으면, 서버에서 `docker compose` 명령을 쓸 때 main의 compose 파일이 롤백한 이미지와 함께 쓰인다.

## 4. 자주 쓰는 명령

| 하려는 것 | 명령 |
|---|---|
| 상태 | `docker compose ps` |
| 다시 배포 | GitHub Actions → Deploy → Run workflow ([2-2](#2-2-다시-배포하기-run-workflow)) |
| 마지막으로 성공한 배포 커밋 | `cat .git/commitmate-deployed-sha` · 지금 서버 커밋은 `git log --oneline -1` |
| 직전 성공 커밋으로 롤백 | `bash scripts/deploy.sh --rollback <커밋 전체 SHA>` ([3장](#3-롤백)) |
| 서버에 남은 이미지 | `docker image ls 'ghcr.io/pprojectpowerrangers/*'` (`deployed` = 지금 배포된 것) |
| 앱 로그 (실시간) | `docker compose logs -f --tail 100 app` |
| DB 로그 | `docker compose logs --tail 100 mysql` |
| 앱만 재시작 | `docker compose restart app` |
| 전부 중지 (데이터 유지) | `docker compose down` |
| DB 접속 | `docker compose exec mysql sh -c 'mysql -u commitmate -p"$MYSQL_PASSWORD" commitmate'` |
| 디스크 | `df -h` · `docker system df` |
| 안 쓰는 이미지 정리 | `docker image prune -f` |
| 메모리 | `free -h` |
| DB 비밀번호 변경 | [부록 A](#부록-a-db-비밀번호-바꾸기) (`.env`만 바꾸지 않는다) |

## 5. IP가 바뀌었을 때

탄력적 IP 연결이 유지되면 인스턴스 중지 → 시작에도 주소는 바뀌지 않는다. 실제 주소가 바뀐 경우에만 아래 절차를 진행한다.

1. 새 IP 확인: 콘솔 인스턴스 상세 → 퍼블릭 IPv4 주소. 또는 서버 안에서
   ```bash
   TOKEN=$(curl -sX PUT http://169.254.169.254/latest/api/token -H "X-aws-ec2-metadata-token-ttl-seconds: 60")
   curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/public-ipv4
   ```
2. 새 IP로 SSH 접속, `docker compose ps`와 `curl -i http://localhost:8080/actuator/health`로 앱 스택 상태 확인
3. DuckDNS의 IP를 새 공인 IP로 갱신한 뒤, 내 PC에서 `curl.exe -i https://<도메인>/api/projects`로 확인
4. **GitHub 시크릿 `EC2_HOST`를 새 IP로 수정**: 레포 Settings → Secrets and variables → Actions → `EC2_HOST` → 연필 아이콘(Update). 안 바꾸면 다음 자동 배포가 `Connection timed out`으로 실패한다. `EC2_HOST_KEY`는 그대로 둔다
5. IP가 바뀐 동안 실패한 배포가 있었으면 Actions에서 Run workflow ([2-2](#2-2-다시-배포하기-run-workflow))
6. **팀 채널에 새 주소 공유** (Swagger·프론트 연결·시연 자료의 주소도 함께 바꾼다)

탄력적 IP는 중지 중에도 유지되므로 IP 유지만을 위해 인스턴스를 켜 둘 필요는 없다. 비용은 [8번](#8-비용과-정리)을 참고한다.

## 6. 막혔을 때

| 증상 | 확인할 것 |
|---|---|
| 내 PC에서 접속 안 됨 | 인스턴스 실행 여부, 탄력적 IP 연결 및 DuckDNS 일치 여부, 보안 그룹 80/443 규칙, `docker compose ps` |
| SSH 접속 안 됨 | IP 변경 여부, 보안 그룹 22번 규칙, `.pem` 권한 |
| Actions의 Deploy가 빨간불 | 로그 메시지로 [2-3](#2-3-배포가-멈췄을-때) 표에서 찾기 |
| 서버 빌드 중 `Killed` (처음 배포·비상 수동 배포) | 메모리 부족 → `free -h`로 스왑 확인, 인스턴스 유형 |
| mysql이 계속 `starting` | `docker compose logs mysql`, `.env`만 바꾸고 DB 계정 비밀번호는 그대로가 아닌지 ([부록 A](#부록-a-db-비밀번호-바꾸기)) |
| app이 계속 재시작 | `docker compose logs app`에서 DB 접속 에러, `jwt.secret은 32바이트 이상` 메시지면 `.env`의 `JWT_SECRET` 확인 |
| 헬스체크 401 | 보안 설정에서 `/actuator/health`의 `permitAll`이 빠지지 않았는지 (`SecurityConfig`) |
| 디스크 부족 | `docker system df` → `docker image prune -f` |

해결한 문제는 [troubleshooting/](troubleshooting/)에 "문제 → 원인 → 대안 → 선택 이유 → 전후 결과"로 남긴다.

## 7. 접근 권한

- SSH 키(`.pem`)를 가진 사람만 서버에 들어갈 수 있다. 키는 레포·채팅에 올리지 않는다
- 서버의 `.env`는 서버에만 있다. 다른 사람이 배포해야 하면 키 전달 방식을 팀에서 먼저 정한다
- 배포 시크릿 3개는 레포 관리자만 등록·수정할 수 있고, 등록한 뒤에는 관리자도 값을 다시 볼 수 없다
- 배포 키는 사람이 쓰는 `.pem`과 분리했다. 유출되면 서버 `~/.ssh/authorized_keys`에서 `github-actions-deploy` 줄만 지우고 [1-9](#1-9-자동-배포-연결-처음-한-번)의 1번으로 새로 만든다
- main에 병합되면 서버에 배포된다. 그래서 main 병합은 리뷰 2명 이상 승인 + CI 통과를 거친다

## 8. 비용과 정리

| 상태 | 요금 |
|---|---|
| 실행 중 | 인스턴스 + 디스크 + 공인 IPv4(탄력적 IP) |
| 중지 | 디스크 + 할당된 탄력적 IP (인스턴스 실행 요금은 없음, IP 유지) |
| 종료 | 남은 디스크·스냅샷·할당된 탄력적 IP는 계속 요금이 발생할 수 있음 |

- 실제 비용·크레딧 적용 여부는 AWS 콘솔과 [공인 IPv4 요금 안내](https://aws.amazon.com/vpc/pricing/)에서 확인한다
- 프로젝트가 끝나면 인스턴스를 **종료**하고, 더 이상 필요하지 않은 탄력적 IP도 해제(Release)한다. 필요한 DB 데이터는 먼저 백업:
  ```bash
  docker compose exec -T mysql sh -c 'mysqldump --no-tablespaces -u commitmate -p"$MYSQL_PASSWORD" commitmate' > backup.sql
  ```
  (`--no-tablespaces`: 앱 계정에는 PROCESS 권한이 없어서 이 옵션이 없으면 덤프가 에러로 끝난다)

## 9. 실제 배포 기록

수치는 실제로 잰 것만 적는다. 첫 빌드와 이후 자동 배포를 구분한다.

| 날짜 | 인스턴스 | 첫 빌드 소요 | 재부팅 복구 | 메모 |
|---|---|---|---|---|
| 2026-12-02 | (기록 필요) | (기록 필요) | 두 컨테이너 자동 복구 확인 | 탄력적 IP 할당 불가(학교 계정 권한) |

### 2026-12-16 GHCR 전환 전후 실측

프론트만 변경한 #129·#133의 평균과 #134를 비교했다. **EC2 작업은 45.01초에서 33.15초로 짧아졌지만, 이미지 빌드를 포함한 전체 배포 시간은 49.33초에서 112.02초로 늘었다.** [원인과 비교 한계](troubleshooting/slow-deploy-server-build.md#전후-결과)

| SSH 시작 (KST) | Deploy | PR · 변경 범위 | 배포 커밋 | 방식 | Actions 이미지 빌드 | EC2 작업 | 전체 배포 |
|---|---|---|---|---|---:|---:|---:|
| 17:28:59 | [#46](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49753657105) | #129 프론트 | `579110f` | 서버 빌드 | — | 46.55초 | 53.04초 |
| 18:55:20 | [#47](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49769081090) | #131 백엔드·프론트 | `6eac109` | 서버 빌드 | — | 152.17초 | 158.33초 |
| 19:04:54 | [#48](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49770838973) | #132 백엔드·프론트 | `7773ba4` | 서버 빌드 | — | 155.91초 | 157.42초 |
| 19:19:01 | [#50](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49773469535) | #133 프론트 | `54e843c` | 서버 빌드 | — | 43.46초 | 45.61초 |
| 19:30:12 | [#51](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49774916448) | #135 배포 방식 전환 | `351f96c` | GHCR 최초 | 195.07초 | 38.93초 | 242.57초 |
| 19:36:51 | [#52](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49776512943) | #134 프론트 | `84a5436` | GHCR | 71.28초 | 33.15초 | 112.02초 |

- **전체 배포**는 Deploy의 첫 작업 로그부터 HTTPS 헬스체크 통과까지다. CI와 첫 러너 배정 대기는 제외하고 작업 간 대기는 포함했다. **EC2 작업**은 SSH 실행 직전부터 같은 헬스체크 통과까지다. 서비스 중단 시간은 측정하지 않았다.
- **Actions 이미지 빌드**는 app·nginx 병렬 작업 중 첫 로그부터 두 작업 모두 끝날 때까지다. 업로드와 캐시 저장, 정리를 포함한다. 서버 빌드 때는 EC2 작업 안에서 이미지를 만들었다.
- [Deploy #49](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49771190539)는 CI 취소로 건너뛰었다. #133은 CI 재실행 후 성공한 #50만 집계했다.

| PR | 최대 RAM (MiB) | 최대 사용률 | 최소 가용 RAM (MiB) | 최대 스왑 사용 (MiB) | 스왑 읽기 (MiB) | 스왑 쓰기 (MiB) |
|---|---:|---:|---:|---:|---:|---:|
| #129 | 1,483.2 | 77.8% | 422.7 | 827.1 | 56.41 | 135.95 |
| #131 | 1,510.4 | 79.2% | 395.5 | 1,145.5 | 231.95 | 535.39 |
| #132 | 1,631.1 | 85.6% | 274.9 | 1,145.1 | 302.77 | 655.29 |
| #133 | 1,541.6 | 80.9% | 364.4 | 769.2 | 30.91 | 56.89 |
| #135 | 1,371.1 | 71.9% | 534.8 | 714.5 | 6.05 | 6.90 |
| #134 | 1,257.2 | 66.0% | 648.7 | 700.8 | 3.47 | 0.00 |

EC2 작업 구간에서 서버 전체를 1초마다 관측했다. RAM 사용량은 `/proc/meminfo`의 `MemTotal - MemAvailable`, 스왑 사용량은 `SwapTotal - SwapFree`다. 스왑 읽기·쓰기는 구간 내 첫 표본과 마지막 표본의 `/proc/vmstat` 카운터(`pswpin`, `pswpout`) 차이에 페이지 크기를 곱했다. #134에서는 스왑이 이미 약 701 MiB 사용 중이었고 추가 쓰기가 없었다.

### 기존 서버 빌드 이력

Deploy #40~45는 Actions의 `EC2에 배포` 단계에서 SSH 실행 직전(실행 스크립트 출력 종료)부터 `헬스체크 통과` 로그까지의 차이를 0.1초 단위로 반올림했다. CI, 대기 시간, 별도 이미지 빌드 작업은 제외했다. 커밋은 각 로그의 `배포 커밋`을 기준으로 적었다. 전환 후에도 같은 구간을 측정한다.

| 시작 시각 (KST) | 방식 | 커밋 | build job | SSH 시작 ~ 헬스체크 통과 | 실행 기록 및 변경 범위 |
|---|---|---|---|---|---|
| 2026-12-15 13:13 | 서버 빌드 (전환 전) | `c1b841e` | 없음 | 43.6초 | [Deploy #40](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49461304102) · PR #126 · 프론트 |
| 2026-12-15 13:22 | 서버 빌드 (전환 전) | `fd6b4fa` | 없음 | 152.5초 | [Deploy #41](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49462487498) · PR #120 · 백엔드·프론트 |
| 2026-12-16 01:21 | 서버 빌드 (전환 전) | `c1f279a` | 없음 | 155.1초 | [Deploy #42](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49588195475) · PR #130 · 백엔드·프론트 |
| 2026-12-16 01:24 | 서버 빌드 (전환 전) | `c4cee8e` | 없음 | 142.1초 | [Deploy #43](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49588611082) · PR #127 · 백엔드 |
| 2026-12-16 12:16 | 서버 빌드 (전환 전) | `ec586f6` | 없음 | 157.2초 | [Deploy #44](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49708609838) · PR #125 · 백엔드·프론트 |
| 2026-12-16 15:55 | 서버 빌드 (전환 전) | `5aede31` | 없음 | 62.9초 | [Deploy #45](https://github.com/pProjectPowerRangers/commitMate/actions/runs/49739052597) · PR #128 · 프론트 |

## 부록 A. DB 비밀번호 바꾸기

[1-6](#1-6-코드-받기와-env)에서 말한 대로 `.env`만 바꾸면 앱이 DB에 접속하지 못한다. **데이터가 있는 서버에서는 볼륨도 지우지 않는다.** DB 안의 계정 비밀번호를 먼저 바꾸고, 같은 값으로 `.env`를 바꾼 뒤 컨테이너를 다시 만든다.

```bash
cd ~/commitMate

# 1. 새 비밀번호 만들기 (화면·채팅에 옮기지 않는다)
NEW_PW=$(openssl rand -hex 16)
NEW_ROOT_PW=$(openssl rand -hex 16)

# 2. DB 계정 비밀번호 변경 (지금 root 비밀번호로 접속, SQL은 표준 입력으로 넘겨 프로세스 목록에 남지 않게)
printf "ALTER USER 'commitmate'@'%%' IDENTIFIED BY '%s';\nALTER USER 'root'@'%%' IDENTIFIED BY '%s';\nALTER USER 'root'@'localhost' IDENTIFIED BY '%s';\n" \
  "$NEW_PW" "$NEW_ROOT_PW" "$NEW_ROOT_PW" \
  | docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD"'

# 3. .env를 같은 값으로 변경 (확인이 끝나면 백업은 지운다)
cp .env .env.bak && chmod 600 .env.bak
sed -i "s/^MYSQL_PASSWORD=.*/MYSQL_PASSWORD=$NEW_PW/; s/^MYSQL_ROOT_PASSWORD=.*/MYSQL_ROOT_PASSWORD=$NEW_ROOT_PW/" .env

# 4. 새 환경 변수로 mysql·app 컨테이너 다시 만들기 (볼륨 유지, 수십 초 중단)
docker compose up -d

# 5. 확인
docker compose ps
curl -s http://localhost:8080/actuator/health
docker compose exec -T mysql sh -c 'mysql -u commitmate -p"$MYSQL_PASSWORD" commitmate -e "select count(*) from skill"'
rm .env.bak
```

- 2번이 에러로 끝나면 3번 이후로 가지 않는다 (DB와 `.env`가 어긋나면 앱이 접속하지 못한다)
- 앱 계정만 바꾸려면 2번에서 root 두 줄을, 3번에서 `MYSQL_ROOT_PASSWORD` 부분을 뺀다
- 로컬 compose에서 검증 (2026-12-05): 변경 후 데이터 유지(skill 44개), mysql healthy, `/actuator/health` 200, app 재시작 0회
- `docker compose down -v`(볼륨 삭제)는 **데이터를 버려도 되는 초기 환경에서만** 쓴다
