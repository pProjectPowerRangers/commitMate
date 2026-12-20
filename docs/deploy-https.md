# HTTPS 배포 (D-8, #44)

Nginx가 프론트 화면과 `/api`를 한 도메인(`https://<도메인>`)으로 묶고, Let's Encrypt 인증서로 HTTPS를 연다.
EC2 기본 배포 절차(서버 준비, `.env`, 자동 배포)는 `docs/deploy.md`(#82)를 따르고, 이 문서는 D-8에서 바뀌는 부분만 다룬다.

## 구성

```
브라우저 ──https:443──▶ nginx ─┬─ /            → 프론트 빌드 결과물 (React Router 주소는 index.html)
         ──http:80───▶  (301)  └─ /api/...     → app:8080 (같은 도메인이라 CORS·쿠키 문제가 없다)
                          ▲
             certbot ─────┘ 인증서(certbot-conf 볼륨)를 12시간마다 갱신 확인, nginx는 6시간마다 다시 읽음
app:8080 → 서버 안(127.0.0.1)에만 열림. mysql:3307도 그대로 서버 안에만
```

| 파일 | 역할 |
|---|---|
| `frontend/Dockerfile` | 프론트를 빌드해 Nginx 이미지에 넣는다 |
| `frontend/nginx/*.template` | 인증서 없음 → HTTP 전용, 있음 → HTTPS + http 리다이렉트. 시작 때 `40-select-conf.sh`가 고른다 |
| `docker-compose.yml` | `nginx`, `certbot` 서비스 추가. app 8080은 127.0.0.1에만 |
| `scripts/init-cert.sh` | 처음 한 번 인증서 발급 후 Nginx를 HTTPS로 전환 |
| `scripts/deploy.sh` | `.env`의 `DOMAIN` 확인, 헬스체크에 Nginx 경유 공개 API(인증서 발급 후엔 HTTPS 검증) 추가 |

## 1. 도메인 (DuckDNS, 무료)

1. https://www.duckdns.org 에 로그인하고 서브도메인을 만든다 (예: `commitmate` → `commitmate.duckdns.org`)
2. `current ip`에 EC2 **탄력적 IP**를 넣고 update ip
3. 내 PC에서 확인: `nslookup commitmate.duckdns.org` → EC2 탄력적 IP가 나와야 한다

> 탄력적 IP가 연결되어 있으므로 인스턴스를 **중지→시작해도 공인 IP가 유지된다.** 실제 공인 IP가 변경된 경우에만 DuckDNS의 IP와 GitHub 시크릿 `EC2_HOST`를 함께 고친다.
> 인증서는 도메인에 발급되므로 IP가 바뀌어도 다시 받을 필요는 없다.

## 2. 보안 그룹 (인바운드)

| 포트 | 소스 | 용도 |
|---|---|---|
| 22 | 기존 그대로 | SSH |
| 80 | 0.0.0.0/0 | 인증서 발급·갱신 확인, https로 이동 |
| 443 | 0.0.0.0/0 | 서비스 |
| ~~8080~~ | — | **HTTPS 확인 후 삭제.** app은 이제 127.0.0.1에만 열려서 규칙이 있어도 접속되지 않는다 |

## 3. 서버 `.env`에 추가

```
DOMAIN=commitmate.duckdns.org
# 선택. 비우면 이메일 없이 등록
CERTBOT_EMAIL=
```

값 뒤에 주석을 붙이지 말고 주석은 별도 줄에 쓴다 (스크립트는 compose와 같은 규칙으로 `공백 + #` 뒤를 버리지만, 헷갈리지 않게).

`DOMAIN`이 없으면 `deploy.sh`가 배포를 멈춘다. **신규 서버에서 첫 배포 전에 서버 `.env`에 먼저 넣어 둔다.**

## 4. 첫 배포와 인증서 발급

신규 서버에서는 인증서가 없는 상태로 `nginx`를 기동하면 HTTP 전용 설정으로 뜬다. 이후 서버에서 한 번만:

```bash
cd ~/commitMate
bash scripts/init-cert.sh --staging   # 연습용 인증서로 절차 확인 (발급 횟수 제한에 안 걸림)
bash scripts/init-cert.sh             # 실제 인증서로 교체
```

스크립트가 도메인 → 서버 IP 일치를 먼저 확인하고, 발급 후 Nginx를 재시작해 `https 응답: 200 / http 응답: 301`을 확인한다.
이후 자동 배포(`deploy.sh`가 이미지를 받아 `docker compose up -d --no-build`)에서도 인증서 볼륨이 유지되므로 HTTPS 설정으로 뜬다.

자동 배포(`deploy.sh`)의 성공 기준:

| Nginx 상태 | 확인하는 요청 | 성공 |
|---|---|---|
| 인증서 발급 전 (http 200) | `http://localhost/api/projects` | 200 (Nginx → app 프록시) |
| 인증서 발급 후 (http 301) | `https://$DOMAIN/api/projects` (서버 자신에게, **인증서 검증 포함**) | 200 |

인증서가 만료됐거나 연습용(staging)이면 검증에 실패해 배포가 실패로 기록된다. **`--staging` 확인 뒤에는 바로 실제 인증서로 교체**하고 다음 배포를 진행한다.

## 5. 확인

내 PC에서:

```powershell
curl.exe -I http://commitmate.duckdns.org/          # 301, Location: https://...
curl.exe -I https://commitmate.duckdns.org/         # 200
curl.exe -i https://commitmate.duckdns.org/api/projects   # 200 (공개 목록)
```

Swagger는 8080 대신 `https://<도메인>/swagger-ui/index.html`로 연다 (`/swagger-ui`, `/v3/api-docs`를 Nginx가 app으로 넘긴다).

브라우저에서 로그인 → 새로고침 후에도 로그인이 유지되면 재발급 쿠키(Secure, Path=/api/auth)가 HTTPS에서 동작하는 것이다.

갱신 확인(서버):

```bash
docker compose run --rm --entrypoint certbot certbot certificates      # 만료일
docker compose run --rm --entrypoint certbot certbot renew --dry-run   # 갱신 연습
```

Let's Encrypt는 만료 알림 메일을 보내지 않으므로, 시연·사용자 테스트(D-10) 전에 만료일을 한 번 확인한다.

## 문제 해결

| 증상 | 확인할 것 |
|---|---|
| `init-cert.sh`가 IP 불일치로 멈춤 | DuckDNS IP가 EC2의 현재 탄력적 IP와 일치하는지, 탄력적 IP가 인스턴스에 연결되어 있는지 |
| certbot `Timeout during connect` | 보안 그룹 80 규칙, `docker compose ps`에서 nginx 상태 |
| 배포 후 화면은 뜨는데 API 502 | `docker compose logs app` (app이 아직 시작 중이거나 실패) |
| 로그인 후 새로고침하면 로그아웃됨 | http로 접속하지 않았는지. 재발급 쿠키는 Secure라 https에서만 저장된다 |
| CORS 403 | 서버 `.env`의 `DOMAIN`이 실제 접속 주소와 같은지 (app은 `https://$DOMAIN`만 허용) |
