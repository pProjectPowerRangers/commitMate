# commitMate

## 실행 방법
### 준비물
- JDK 25, Node.js 26, Docker Desktop

### 1. DB 실행
`.env.example`을 복사해 `.env`를 만들고 비밀번호를 채운 뒤:
docker compose up -d mysql

(`mysql`을 빼고 `docker compose up -d`를 하면 백엔드 앱 컨테이너까지 같이 떠요. 로컬 개발 중에는 IntelliJ로 띄우니까 DB만 띄우면 돼요.)

### 2. 백엔드
`backend/src/main/resources/application-local.yml.example`을 복사해
`application-local.yml`을 만들고 비밀번호를 채운 뒤, IntelliJ에서 backend 폴더를 열어 실행

### 3. 프론트엔드
cd frontend
npm install
npm run dev
# commitMate

## 배포 (EC2)
전체 절차(처음 배포, 자동 배포, 롤백, IP가 바뀌었을 때)는 [docs/deploy.md](docs/deploy.md), 시연 전 확인은 [docs/demo-checklist.md](docs/demo-checklist.md)

main에 병합되면 CI 통과 후 GitHub Actions가 서버에 자동으로 배포해요. 아래는 서버를 처음 만들 때만 해요.

서버에서 레포를 받고 `.env`를 만든 뒤:

    docker compose up -d --build

- 앱은 `prod` 프로필로 뜨고, DB 접속 정보는 `.env`의 값을 환경 변수로 받아요 (`backend/src/main/resources/application-prod.yml`)
- 헬스체크: `curl http://<서버 주소>:8080/actuator/health` → `{"status":"UP"}`
- 보안 그룹 인바운드는 22(SSH, 키 인증만)와 8080만 열고, 3307(MySQL)은 열지 마세요. 22는 자동 배포 러너의 IP가 매번 바뀌어서 전체에 열어요. 3307은 compose에서 127.0.0.1에만 열어 두어 실수로 열어도 외부에서 접속되지 않지만, 보안 그룹에서도 막아 두세요

