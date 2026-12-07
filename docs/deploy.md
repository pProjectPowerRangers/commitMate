# 배포 절차 (EC2 + Docker Compose)

> 작성 D(우주) · 2026-12-03 · 관련: D-1 [#22](https://github.com/pProjectPowerRangers/commitMate/issues/22), D-6 [#27](https://github.com/pProjectPowerRangers/commitMate/issues/27)
> 시연 전 확인은 [demo-checklist.md](demo-checklist.md), 헬스체크 설계 이유는 [troubleshooting/mysql-healthcheck.md](troubleshooting/mysql-healthcheck.md)

EC2 한 대에서 `docker compose`로 MySQL과 백엔드 앱을 함께 띄운다. 배포 주소에서 `/actuator/health`가 `200`이면 정상이다.

> ⚠️ 탄력적 IP가 없어서(학교 계정 권한) **인스턴스를 중지 → 시작하면 공인 IP가 바뀐다** (재부팅은 유지). 바뀌면 [5. IP가 바뀌었을 때](#5-ip가-바뀌었을-때).

## 0. 구성 한눈에

```
 팀원 (API 호출 · Swagger · curl)
        │  http://<공인 IP>:8080   ※ 프론트 화면 서빙은 D-8(Nginx + HTTPS)에서 추가
        ▼
┌─ EC2 (Ubuntu 24.04) ─────────────────────────────┐
│  보안 그룹: 22(SSH, 접속자 IP만) · 8080(전체)       │
│                                                   │
│  docker compose (restart: unless-stopped)         │
│  ┌──────────────────┐     ┌────────────────────┐  │
│  │ app :8080         │────▶│ mysql :3306         │  │
│  │ Spring Boot, prod │ TCP │ MySQL 8.4           │  │
│  └──────────────────┘     │ 볼륨: mysql-data    │  │
│                            └────────────────────┘  │
│  .env (비밀번호, git에 안 올라감)                    │
└───────────────────────────────────────────────────┘
```

| 항목 | 값 | 비고 |
|---|---|---|
| 앱 포트 | 8080 | 보안 그룹에서 열림 |
| MySQL 포트 | 호스트 `127.0.0.1:3307` → 컨테이너 3306 | 서버 안에서만 접속된다. 보안 그룹에서도 열지 않는다 |
| 앱 프로필 | `prod` | DB 접속 정보는 환경 변수로 받음 (`application-prod.yml`) |
| 비밀값 | 서버의 `.env` | `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD`, `JWT_SECRET` |
| 기동 순서 | mysql이 healthy가 된 뒤 app | 헬스체크: TCP + 앱 계정 + `SELECT 1` |
| 재부팅 | 두 컨테이너 모두 자동 복구 | Docker 자동 시작(`systemctl enable docker`) + `restart: unless-stopped` |

## 1. 처음 배포

### 1-1. EC2 인스턴스 만들기 (AWS 콘솔)

| 항목 | 값 | 이유 |
|---|---|---|
| 리전 | 서울 `ap-northeast-2` | |
| AMI | Ubuntu Server 24.04 LTS | `docker.io` 패키지로 바로 설치 |
| 인스턴스 유형 | t3.small (메모리 2GB) 이상 | 서버에서 Gradle 빌드 + MySQL + Spring을 함께 돌린다. 1GB는 빌드 중 메모리 부족 위험 |
| 키 페어 | 새로 만들고 `.pem` 보관 | 잃어버리면 접속 불가 |
| 스토리지 | 20GB gp3 | Docker 이미지 + DB 데이터 |
| 퍼블릭 IP 자동 할당 | **활성화** | 끄면 외부에서 접속할 주소가 없다 |

### 1-2. 보안 그룹 (인바운드)

| 포트 | 소스 | 용도 |
|---|---|---|
| 22 | 접속하는 사람의 IP만 | SSH |
| 8080 | 0.0.0.0/0 | 백엔드 (D-8 Nginx 적용 후 80/443으로 교체) |

3307(MySQL)은 추가하지 않는다.

### 1-3. 접속

공인 IP는 콘솔의 인스턴스 상세 → **퍼블릭 IPv4 주소**에서 확인한다.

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

### 1-5. 스왑 2GB (빌드 중 메모리 부족 대비)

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
EOF
chmod 600 .env
```

- 비밀번호는 서버에서 랜덤으로 만들어 채팅·문서에 옮기지 않는다
- **DB가 만들어진 뒤에는 `.env`만 바꾸지 않는다.** MySQL은 처음 초기화할 때의 비밀번호를 기억해서 앱이 접속하지 못한다. 바꾸는 방법은 [부록 A](#부록-a-db-비밀번호-바꾸기)
- `JWT_SECRET`은 로그인 토큰 서명 키다 (32바이트 이상, 없으면 앱이 시작하지 않는다). **한 번 정하면 바꾸지 않는다.** 바꾸면 발급된 로그인 토큰이 모두 무효가 된다

### 1-7. 실행과 확인

```bash
docker compose up -d --build
docker compose ps            # mysql: Up (healthy), app: Up
docker compose logs -f app   # "Started BackendApplication" 확인 후 Ctrl+C
curl -i http://localhost:8080/actuator/health
```

첫 빌드는 Gradle 의존성을 받느라 몇 분 걸린다.

내 PC에서:

```powershell
curl.exe -i http://<공인 IP>:8080/actuator/health
```

`200`과 `{"status":"UP"}`가 나오면 끝. **공인 IP는 팀 채널에만 공유한다** (레포는 공개).

### 1-8. 재부팅 확인

```bash
sudo reboot
# 1~2분 뒤 다시 접속
cd ~/commitMate && docker compose ps   # 두 컨테이너가 모두 다시 떠 있어야 함
```

## 2. 업데이트 배포

```bash
cd ~/commitMate
git pull
docker compose up -d --build
docker compose ps
curl -s http://localhost:8080/actuator/health
```

- DB 데이터(볼륨)는 그대로 유지된다
- 배포 중 앱이 수십 초 내려가 있다 (무중단 아님)
- D-7(GitHub Actions 자동 배포)이 끝나면 main 병합만으로 이 과정이 자동으로 된다
- 새 환경 변수가 필요한 변경이면 `git pull` 전에 `.env`에 먼저 추가한다. 예: `JWT_SECRET`이 없는 서버(#68 이전에 만든 서버)는
  ```bash
  echo "JWT_SECRET=$(openssl rand -base64 48)" >> .env
  ```

## 3. 롤백

새 버전이 안 뜨거나 핵심 흐름이 깨졌을 때, 직전 정상 커밋으로 되돌린다.

```bash
cd ~/commitMate
git log --oneline -5                 # 되돌릴 커밋 확인
git switch --detach <정상 커밋 해시>
docker compose up -d --build
curl -s http://localhost:8080/actuator/health
```

- **`docker compose down -v`는 쓰지 않는다.** `-v`는 DB 데이터까지 지운다
- 원인을 고친 뒤 `git switch main && git pull`로 돌아와서 다시 업데이트 배포
- JPA `ddl-auto: update`라서 새 버전이 추가한 컬럼·테이블은 롤백해도 DB에 남는다 (옛 코드는 무시하므로 대부분 문제없음)

## 4. 자주 쓰는 명령

| 하려는 것 | 명령 |
|---|---|
| 상태 | `docker compose ps` |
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

학교 계정은 실습 세션이 끝날 때 인스턴스가 자동으로 중지될 수 있다. 시연 전에는 반드시 현재 IP를 확인한다.

1. 새 IP 확인: 콘솔 인스턴스 상세 → 퍼블릭 IPv4 주소. 또는 서버 안에서
   ```bash
   TOKEN=$(curl -sX PUT http://169.254.169.254/latest/api/token -H "X-aws-ec2-metadata-token-ttl-seconds: 60")
   curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/public-ipv4
   ```
2. 새 IP로 SSH 접속, `docker compose ps`로 두 컨테이너가 떠 있는지 확인 (재시작 정책으로 자동 복구됨)
3. 내 PC에서 `curl.exe -i http://<새 IP>:8080/actuator/health`
4. **팀 채널에 새 주소 공유** (Swagger·프론트 연결·시연 자료의 주소도 함께 바꾼다)

IP 변경을 줄이려면 작업이 끝나도 인스턴스를 중지하지 않고 켜 둔다 (비용은 [8번](#8-비용과-정리)).

## 6. 막혔을 때

| 증상 | 확인할 것 |
|---|---|
| 내 PC에서 접속 안 됨 | IP가 바뀌지 않았는지(5번), 보안 그룹 8080 규칙, `docker compose ps` |
| SSH 접속 안 됨 | IP 변경 여부, 보안 그룹 22번 소스가 지금 내 IP인지, `.pem` 권한 |
| 빌드 중 `Killed` | 메모리 부족 → `free -h`로 스왑 확인, 인스턴스 유형 |
| mysql이 계속 `starting` | `docker compose logs mysql`, `.env`만 바꾸고 DB 계정 비밀번호는 그대로가 아닌지 ([부록 A](#부록-a-db-비밀번호-바꾸기)) |
| app이 계속 재시작 | `docker compose logs app`에서 DB 접속 에러, `jwt.secret은 32바이트 이상` 메시지면 `.env`의 `JWT_SECRET` 확인 |
| 헬스체크 401 | 보안 설정에서 `/actuator/health`의 `permitAll`이 빠지지 않았는지 (`SecurityConfig`) |
| 디스크 부족 | `docker system df` → `docker image prune -f` |

해결한 문제는 [troubleshooting/](troubleshooting/)에 "문제 → 원인 → 대안 → 선택 이유 → 전후 결과"로 남긴다.

## 7. 접근 권한

- SSH 키(`.pem`)를 가진 사람만 서버에 들어갈 수 있다. 키는 레포·채팅에 올리지 않는다
- 서버의 `.env`는 서버에만 있다. 다른 사람이 배포해야 하면 키 전달 방식을 팀에서 먼저 정한다
- D-7 자동 배포를 붙이면 GitHub Actions 시크릿에 SSH 키를 넣게 된다 (레포 관리자만 접근)

## 8. 비용과 정리

| 상태 | 요금 |
|---|---|
| 실행 중 | 인스턴스 + 디스크 |
| 중지 | 디스크만 (대신 IP가 바뀜) |
| 종료 | 없음 (디스크도 삭제) |

- 크레딧이 넉넉하면 프로젝트 기간에는 켜 둔다
- 프로젝트가 끝나면 인스턴스를 **종료**한다. 필요한 DB 데이터는 먼저 백업:
  ```bash
  docker compose exec -T mysql sh -c 'mysqldump --no-tablespaces -u commitmate -p"$MYSQL_PASSWORD" commitmate' > backup.sql
  ```
  (`--no-tablespaces`: 앱 계정에는 PROCESS 권한이 없어서 이 옵션이 없으면 덤프가 에러로 끝난다)

## 9. 실제 배포 기록

수치는 실제로 잰 것만 적는다.

| 날짜 | 인스턴스 | 첫 빌드 소요 | 재부팅 복구 | 메모 |
|---|---|---|---|---|
| 2026-12-02 | (기록 필요) | (기록 필요) | 두 컨테이너 자동 복구 확인 | 탄력적 IP 할당 불가(학교 계정 권한) |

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
