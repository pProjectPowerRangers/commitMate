# 모니터링 (Prometheus + Grafana)

> 작성 D(우주) · 2026-12-16 · 파일: `monitoring/`, `backend/build.gradle`, `application.yml`, `SecurityConfig` · 배포 절차: [deploy.md](deploy.md)

배포된 서버가 **지금 어떤 상태인지 숫자로 계속 쌓아 두고 그래프로 본다.** 요청이 얼마나 오는지, 얼마나 걸리는지, 얼마나 실패하는지, 서버 자원이 얼마나 남았는지를 본다. 부하를 만드는 도구(k6 등)와는 역할이 다르다. 부하 테스트를 한다면, 부하를 거는 동안 서버 쪽에서 무슨 일이 일어나는지를 여기서 본다.

## 0. 구성

```
┌─ EC2 ───────────────────────────────────────────────────────────────┐
│  앱 스택 (루트 docker-compose.yml, 배포마다 교체)                     │
│   nginx ── app:8080 ── mysql                                         │
│             │  /actuator/prometheus  (Nginx는 /actuator를 넘기지 않음) │
│             │                                                        │
│  모니터링 스택 (monitoring/docker-compose.yml, 한 번 띄우면 그대로)    │
│   prometheus ──15초마다 수집──▶ app:8080, node-exporter:9100          │
│        ▲                                                             │
│   grafana  127.0.0.1:3000        node-exporter (서버 CPU·메모리·디스크) │
└──────┬──────────────────────────────────────────────────────────────┘
       │ SSH 터널 (보안 그룹에 3000·9090을 열지 않는다)
   내 PC 브라우저 http://localhost:3000
```

| 항목 | 값 | 이유 |
|---|---|---|
| 스택 분리 | 앱과 다른 compose 프로젝트 `commitmate-monitoring` | 앱을 다시 배포해도 Prometheus·Grafana는 재시작되지 않아 배포 전후 그래프가 이어진다 |
| 앱 연결 | Prometheus가 앱 네트워크 `commitmate_default`에 함께 붙는다 | app의 8080은 호스트 127.0.0.1에만 열려 있어서 컨테이너 네트워크로 접속한다 |
| 공개 범위 | 모든 포트를 `127.0.0.1`에만 연다 | 지표·대시보드는 내부 정보다. 내 PC에서는 SSH 터널로 본다 |
| 앱 지표 엔드포인트 | `/actuator/prometheus`는 **prod 프로필에서만** 연다 (`application-prod.yml`) | 로컬·CI에서는 열리지 않는다. 서버에서는 8080이 127.0.0.1에만 열려 있고 Nginx가 `/actuator`를 넘기지 않아 외부에서 안 보인다. 8080을 외부에 직접 여는 설정을 만들면 지표도 노출되므로 그때는 이 설정을 다시 본다 |
| 보관 기간 | 7일 또는 1GB 중 먼저 닿는 쪽 | 디스크 20GB |
| 메모리 상한 | Prometheus 256MB, Grafana 384MB, node-exporter 64MB (합계 상한 704MB) | 2GB 서버에서 앱·MySQL 몫을 지킨다. 상한은 최대치이고, 평소 사용량은 EC2에서 [1장](#1-처음-띄우기-서버에서-한-번)대로 재서 판단한다 |
| 대시보드 | `monitoring/grafana/dashboards/commitmate-core.json` 자동 등록 | 화면에서 고친 내용은 남지 않는다. 바꾸려면 JSON을 PR로 고친다 |

## 1. 처음 띄우기 (서버에서 한 번)

이 변경이 main에 병합되어 자동 배포된 뒤에 한다 (앱이 `/actuator/prometheus`를 열어야 수집된다). **GHCR 배포 전환(서버에서 빌드하지 않음)을 먼저 적용한 뒤 띄운다.** 서버가 배포마다 빌드하면 빌드와 모니터링이 메모리를 다툰다.

```bash
cd ~/commitMate/monitoring
free -h                      # 띄우기 전 available·swap used 기록
echo "GRAFANA_ADMIN_PASSWORD=$(openssl rand -hex 16)" > .env && chmod 600 .env
docker compose up -d
docker compose ps            # prometheus·grafana·node-exporter: Up
free -h                      # 띄운 뒤 available·swap used 기록
docker stats --no-stream     # 컨테이너별 실제 사용량
```

**메모리 판단 기준.** 상한 합계(704MB)는 최대치일 뿐 2GB 서버에서 버틸지는 아직 모른다. 띄운 뒤 하루 정도 Grafana의 "서버 메모리 · 스왑" 패널을 보고:
- available이 300MB 아래로 자주 내려가거나 스왑 사용이 계속 늘면 모니터링을 끈다 (`docker compose down`, 서비스 영향 없음). 그다음 보관 기간을 줄이거나 인스턴스 유형을 다시 검토한다
- 측정값(전후 `free -h`, `docker stats`)은 아래 표에 남긴다

| 날짜 | 띄우기 전 available | 띄운 뒤 available | swap used | Prometheus | Grafana | 메모 |
|---|---|---|---|---|---|---|
| (기록 필요) | | | | | | |

- `.env`는 git이 무시하는 파일이라 배포 검사(서버 작업 트리 변경)에 걸리지 않는다
- 앱 스택보다 **나중에** 띄운다. 앱 네트워크(`commitmate_default`)가 있어야 시작된다
- 수집 확인: `curl -s localhost:9090/api/v1/targets | grep -o '"health":"[a-z]*"'` → 세 개 모두 `up`
- Grafana 비밀번호 확인: `grep GRAFANA_ADMIN_PASSWORD .env` (채팅·문서에 옮기지 않는다)

## 2. 내 PC에서 보기 (SSH 터널)

```powershell
ssh -i "C:\경로\commitmate-key.pem" -N -L 3000:localhost:3000 -L 9090:localhost:9090 ubuntu@<공인 IP>
```

켜 둔 채로 브라우저에서 http://localhost:3000 (Grafana, `admin` / `.env`의 비밀번호) · http://localhost:9090 (Prometheus). 끝나면 Ctrl+C.

## 3. 업데이트와 관리

| 하려는 것 | 명령 (`~/commitMate/monitoring`에서) |
|---|---|
| 설정·대시보드 변경 반영 (PR 병합·자동 배포 뒤) | `docker compose up -d` (설정 파일만 바뀌었으면 `docker compose restart prometheus grafana`) |
| 상태 | `docker compose ps` |
| 로그 | `docker compose logs --tail 50 prometheus` |
| 메모리 | `docker stats --no-stream` |
| 모니터링만 끄기 (앱에 영향 없음) | `docker compose down` (데이터 유지) |

- 자동 배포는 앱 스택만 바꾼다. 모니터링 파일이 바뀌어도 서버의 git에는 들어오지만 컨테이너는 위 명령으로 직접 반영한다
- 서버가 메모리 부족에 몰리면 **모니터링부터 끈다** (`docker compose down`). 서비스에는 영향이 없다

## 4. 지금 보는 지표 ("꼭 볼 것")

대시보드 **CommitMate 핵심 지표**. 앱 지표는 Spring Boot Actuator + Micrometer가 코드 없이 내보내는 것을 쓰고, 승인 409 원인별 지표만 코드로 직접 센다.

| 묶음 | 패널 | 왜 보나 | 지표 |
|---|---|---|---|
| 서비스 개요 | 앱 상태, 초당 요청, 5xx 비율, 전체 p95, 상태 코드별, 느린 API 상위 5 | 배포 직후 에러가 튀는지, 어느 API가 느린지 | `up`, `http_server_requests_seconds_*` |
| 지원자 목록·상세 | p95 | 매칭 점수를 저장하지 않고 조회할 때 계산한다. 지원자가 늘수록 느려지기 쉽다 | `uri=/api/projects/{projectId}/applicants…` |
| 승인 | p95, 상태 코드별 초당 요청 | 비관적 락 승인. 동시 승인 때 지연이 늘거나 409가 생기는지 | `uri=/api/applications/{applicationId}/approve` |
| 승인 409 원인별 | 원인별 분당 횟수, 선택 기간 합계 · 락 재시도 | 409를 응답 에러 코드로 나눈다: PROJECT_008 정원 참 · APPLY_003 모집 마감 · APPLY_008 이미 처리됨 · APPLY_009 락 충돌(데드락 등 DB 동시성 예외 포함) · TEAM_001 이미 팀원. 비관적 락(기본값)에서는 재시도 횟수가 0이며, APPLY_009는 정상적인 처리 상황에서 0을 기대한다 | `commitmate_approval_conflicts_total{reason, lock_mode}`, `commitmate_approval_retries_total{lock_mode}` (코드로 직접 센 지표, `ApplicationService.approve()`) |
| DB 커넥션 풀 | active·pending·idle·max | 락을 오래 잡으면 pending이 생긴다 | `hikaricp_connections_*` |
| 알림 폴링 | 요청/초, p95 | 로그인한 화면마다 30초에 한 번. 가장 자주 불리는 API일 가능성이 크다 | `uri=/api/notifications/unread-count` |
| 비동기 스레드 풀 | queued·active·pool size | Spring 공용 비동기 스레드 풀. 지금 `@Async` 사용처는 알림 리스너뿐이라 알림 처리 지연을 보는 데 쓴다. 다른 `@Async`가 생기면 섞인다 | `executor_*` (`applicationTaskExecutor`) |
| 프로젝트 목록·검색 | p95, 요청/초 | 캐시를 붙이면 전후 비교 기준 | `uri=/api/projects` (GET) |
| 서버 자원 | JVM 힙, GC 멈춤, 메모리·스왑, CPU, 디스크 | 2GB 서버. 스왑을 쓰기 시작하면 전체가 느려진다 | `jvm_*`, `node_*` |

- p95는 `management.metrics.distribution.percentiles-histogram.http.server.requests: true`로 내보낸 버킷에서 계산한다
- `uri` 값은 `{projectId}` 같은 경로 템플릿이라 프로젝트마다 지표가 늘어나지 않는다
- 로그인 필터에서 막힌 요청(토큰 없음 401)은 컨트롤러에 닿기 전이라 `uri="UNKNOWN"`으로 잡힌다
- `executor_*`에는 스케줄러(`taskScheduler`)도 있어서 대시보드는 `name="applicationTaskExecutor"`만 본다

**로컬 검증 (2026-12-16, Windows + Docker Desktop).** 앱(prod 프로필)·MySQL·모니터링 스택을 띄우고 API를 호출해 확인했다.
- 수집 대상 3개(`commitmate-app`, `node`, `prometheus`) 모두 `up`
- 대시보드 쿼리 31개 중 29개가 데이터를 받음. 5xx 비율은 에러가 없어서 비어 있던 것을 `or vector(0)`로 고쳤다. 디스크(`/`)는 Docker Desktop VM에 `/` 마운트가 없어 로컬에서는 비어 있다. **EC2(Ubuntu)에서 처음 띄울 때 확인한다**
- node-exporter의 `/:/host:ro,rslave`는 Docker Desktop에서는 마운트 오류가 나서 로컬 확인 때만 `rslave`를 뺐다. Linux 서버에서는 그대로 쓴다
- 메모리(띄운 직후): Prometheus 약 50MB, Grafana 약 280MB, node-exporter 약 10MB. **EC2(2GB)에서 버틸지는 아직 확인하지 않았다** (1장의 기준으로 판단)

## 5. TODO: 있으면 좋은 것

설정을 조금 하거나 코드 몇 줄이 필요해서 이번에는 넣지 않았다. 하나씩 PR로 추가한다.

- [ ] **알림 실패 수** — `NotificationEventListener`에서 예외가 나면 Counter 증가. "알림이 실패해도 승인 에러율은 0"을 보여주는 근거(D 측정 항목: 이벤트 기반 알림)
- [ ] **배포 다운타임** — `up{job="commitmate-app"}`이 0이던 구간을 패널로. 단, 15초마다 수집하므로 짧은 중단은 놓치고 사용자 관점의 정확한 다운타임은 아니다. 정확히 재려면 배포 중 1초 간격으로 공개 API를 호출해 실패 구간을 재는 방식(예: k6·curl 반복)을 함께 쓴다. GHCR 전환 전후 비교([troubleshooting/slow-deploy-server-build.md](troubleshooting/slow-deploy-server-build.md))
- [ ] **배포 시점 표시** — deploy job이 Grafana annotation API로 커밋 SHA를 남긴다. 배포 전후 그래프 비교가 쉬워진다
- [ ] **토스 결제 외부 API** — 응답 시간·실패율. `RestClient.Builder` 빈으로 만들면 `http_client_requests_seconds`가 자동으로 생긴다. 아니면 Timer 추가 (A와 조율)
- [x] **승인 409 원인별 Counter** — `ApplicationService.approve()`에서 409로 끝나면 에러 코드별로, 낙관적 락 재시도는 따로 센다. 대시보드 "승인 409 원인별" 패널 2개 (C)
- [ ] **AI 추천 이유(Bedrock)** — 켜는 경우 응답 시간·타임아웃(8초) 수 (C와 조율)
- [ ] **인증 실패 구분** — refresh 실패(401), 로그인 실패(AUTH_002) 급증을 코드별 Counter로 (A와 조율)
- [ ] **컨테이너별 자원** — cAdvisor. 메모리를 더 쓰므로 서버 여유를 보고 판단
- [ ] **알림 규칙** — 앱 DOWN, 5xx 비율, 디스크 90% 이상이면 Grafana 알림 (연락 채널을 팀과 정한 뒤)
- [ ] **부하 테스트와 함께 보기** — 부하 테스트(k6 등)를 하게 되면 이 대시보드로 서버 쪽 p95·커넥션 풀·힙을 같이 기록

## 6. 막혔을 때

| 증상 | 확인할 것 |
|---|---|
| `network commitmate_default declared as external, but could not be found` | 앱 스택이 떠 있는지 (`cd ~/commitMate && docker compose ps`). 폴더 이름이 다르면 `docker network ls`로 이름을 찾아 `.env`에 `APP_NETWORK=<이름>` |
| Prometheus Targets에서 `commitmate-app`이 down | 앱이 이 변경 이후 버전으로 배포됐는지 (`/actuator/prometheus`), 401이면 `SecurityConfig`의 permitAll |
| Grafana 패널이 `No data` | 해당 API가 아직 호출되지 않았거나(요청이 있어야 지표가 생긴다), 시간 범위가 너무 짧다 |
| 서버 메모리 부족 | `docker stats --no-stream`. 모니터링부터 끄고 원인을 본다 |
| 앱 스택을 `docker compose down` 했더니 `Network commitmate_default Resource is still in use` | 정상이다. Prometheus가 앱 네트워크에 붙어 있어서 네트워크만 지워지지 않고 남는다. 앱 컨테이너는 정상적으로 내려가고, 명령도 실패하지 않는다. 다시 `docker compose up -d`하면 남은 네트워크를 그대로 써서 Prometheus가 다시 앱에 닿는다. 앱 스택을 완전히 정리하려면 **모니터링을 먼저 내린다** (`cd monitoring && docker compose down` → `cd .. && docker compose down`). 자동 배포는 `down` 없이 `up`만 써서 해당 없다. 로컬 확인 (2026-12-16) |
