# commitMate

## 실행 방법
### 준비물
- JDK 25, Node.js 26, Docker Desktop

### 1. DB 실행
`.env.example`을 복사해 `.env`를 만들고 비밀번호를 채운 뒤:
docker compose up -d mysql

(서비스 이름을 빼면 MySQL·백엔드·Nginx·Certbot 전체를 실행해요. 로컬 개발 중에는 IntelliJ로 백엔드를 띄우니까 DB만 띄우면 돼요.)

### 2. 백엔드
`backend/src/main/resources/application-local.yml.example`을 복사해
`application-local.yml`을 만들고 비밀번호를 채운 뒤, IntelliJ에서 backend 폴더를 열어 실행

### 3. 프론트엔드
cd frontend
npm install
npm run dev

## 배포 (EC2)
전체 절차(처음 배포, 자동 배포, 롤백)는 [docs/deploy.md](docs/deploy.md), HTTPS는 [docs/deploy-https.md](docs/deploy-https.md), 모니터링은 [docs/monitoring.md](docs/monitoring.md), 시연 전 확인은 [docs/demo-checklist.md](docs/demo-checklist.md)

main에 병합되면 CI 통과 후 GitHub Actions가 서버에 자동으로 배포해요. 아래는 서버를 처음 만들 때만 해요.

서버에서 레포를 받고 `.env`를 만든 뒤:

    docker compose up -d --build

- 앱은 `prod` 프로필로 뜨고, DB 접속 정보는 `.env`의 값을 환경 변수로 받아요 (`backend/src/main/resources/application-prod.yml`)
- EC2 내부 헬스체크: `curl http://localhost:8080/actuator/health` → `{"status":"UP"}`. 외부에서는 `https://<도메인>/api/projects`의 HTTP 200으로 Nginx 경유 API를 확인해요
- 보안 그룹 인바운드는 22(SSH, 키 인증만), 80(HTTP), 443(HTTPS)을 열어요. 8080(백엔드), 3307(MySQL), 3000(Grafana), 9090(Prometheus)은 외부에 열지 않아요. 모니터링 화면은 SSH 터널로 접근해요
- EC2는 탄력적 IP를 사용해요. 연결이 유지되면 인스턴스 중지 → 시작에도 DuckDNS와 `EC2_HOST`를 수정할 필요가 없어요

