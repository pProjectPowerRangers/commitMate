# MySQL 헬스체크가 너무 일찍 통과하거나, 정상인데도 실패함

> 작성 D(우주) · 2026-12-03 · 관련: D-1 [#22](https://github.com/pProjectPowerRangers/commitMate/issues/22) · 파일: `docker-compose.yml`

app 컨테이너는 `depends_on: condition: service_healthy`로 MySQL 헬스체크가 통과한 뒤에 뜬다. 그래서 헬스체크가 **너무 일찍 통과하면** app이 DB에 붙지 못하고, **DB가 정상인데 실패하면** app이 아예 뜨지 않는다. 두 문제를 모두 겪었다.

## 문제 1. 첫 초기화 중 임시 서버를 "준비 완료"로 판단

### 문제
처음 쓴 헬스체크:

```yaml
test: ["CMD", "mysqladmin", "ping", "-h", "localhost", "-u", "root", "-p${MYSQL_ROOT_PASSWORD}"]
```

새 볼륨으로 처음 띄울 때, app이 TCP로 붙을 수 있기 전에 이 검사가 통과할 수 있다.

### 원인
- 공식 MySQL 이미지는 첫 초기화 때 계정·DB를 만들려고 **임시 서버를 `--skip-networking`으로 띄운다.** 이 서버는 소켓 연결만 받는다 (로그에 `port: 0`)
- `-h localhost`는 TCP가 아니라 **소켓**으로 접속한다 → 임시 서버에도 통과
- `mysqladmin ping`은 접속이 거부돼도 서버만 살아 있으면 성공으로 처리한다
- 덤: `${MYSQL_ROOT_PASSWORD}`는 compose가 미리 채워 넣어서 `docker inspect`에 root 비밀번호가 그대로 보였다

### 대안
| 대안 | 판단 |
|---|---|
| app의 `restart`에 맡기기 (실패하면 재시작) | 결국 뜨지만 첫 기동이 실패·지연되고 로그가 지저분함 |
| `start_period`·`interval`을 길게 | 시간에 기대는 방식이라 느린 서버에서는 여전히 틀림 |
| **app과 같은 조건으로 검사** (TCP + 앱 계정 + 앱 DB에 `SELECT 1`) | 임시 서버는 TCP가 닫혀 있어서 확실히 실패, 실제 서버에서만 통과 |

### 선택 이유
app이 실제로 쓰는 경로(TCP, `commitmate` 계정, `commitmate` DB)가 열렸는지를 직접 확인하는 게 "준비 완료"의 정의와 같다. 변수는 `$$`로 써서 compose가 아니라 컨테이너 안에서 풀리게 했다 → `docker inspect`에 비밀번호가 찍히지 않는다.

```yaml
test: ["CMD-SHELL", "mysql -h 127.0.0.1 -P 3306 -u \"$$MYSQL_USER\" -p\"$$MYSQL_PASSWORD\" -D \"$$MYSQL_DATABASE\" -e 'SELECT 1' > /dev/null 2>&1"]
start_period: 30s
```

### 전후 결과
로컬(Windows + Docker Desktop)에서 볼륨을 지우고 새로 띄워 측정 (2026-12-02, 시각은 컨테이너 UTC):

| 시각 | MySQL 상태 | 새 헬스체크 |
|---|---|---|
| 12:01:09 | 초기화 전 | 실패 |
| 12:01:14 ~ 18 | **임시 서버** (`port: 0`, 소켓만) | **실패** ← 예전 방식은 여기서 통과할 수 있었음 |
| 12:01:19 | 실제 서버 시작 (`port: 3306`) | 실패 (직전 검사) |
| 12:01:24 | 실제 서버 | 성공 → healthy |

- app은 12:01:25에 시작, **재시작 0회, DB 연결 실패 로그 0건**, 약 9초 만에 기동
- `/actuator/health` → `200 {"status":"UP"}`

## 문제 2. 비밀번호에 공백이 있으면 DB가 정상이어도 실패

### 문제
문제 1을 고친 첫 버전은 변수에 따옴표가 없었다 (`-p$$MYSQL_PASSWORD`). 비밀번호에 공백이나 `*`가 있으면 헬스체크가 실패해서 app이 뜨지 않는다. (리뷰에서 발견)

### 원인
`CMD-SHELL`은 셸이 명령을 해석한다. 따옴표 없는 `$MYSQL_PASSWORD`는 공백에서 여러 인자로 쪼개지고, `*`는 파일 이름으로 풀릴 수 있다. `$$`는 compose의 변수 치환만 피할 뿐, 셸의 인자 분리는 막지 않는다.

### 대안
| 대안 | 판단 |
|---|---|
| 비밀번호를 영문·숫자로만 만들기 (`openssl rand -hex`) | 지금 배포는 이렇게 하지만, 누가 다른 비밀번호를 쓰면 다시 터짐 |
| **사용자명·비밀번호·DB명을 큰따옴표로 감싸기** | 어떤 비밀번호든 한 인자로 전달됨 |

### 선택 이유
비밀번호 규칙에 기대지 않고 명령 자체를 안전하게 만드는 쪽이 맞다. 사용자명과 DB명도 같은 방식으로 감쌌다.

### 전후 결과
같은 DB에 비밀번호가 `pass word*`인 임시 계정을 만들어 비교 (2026-12-02, 로컬):

| 명령 | 결과 |
|---|---|
| `-p$MYSQL_PASSWORD` (따옴표 없음) | `exit=1` — DB는 정상인데 실패 |
| `-p"$MYSQL_PASSWORD"` | `exit=0` |

수정 후 MySQL healthy, `/actuator/health` → `200`, app 재시작 0회. 테스트 계정은 확인 후 삭제했다.

## 함께 고친 것: MySQL 재시작 정책
처음에는 `restart: unless-stopped`가 app에만 있어서, EC2 재부팅 후 app만 다시 뜨고 DB는 멈춰 있을 수 있었다. MySQL에도 같은 정책을 넣었고, EC2에서 `sudo reboot` 후 두 컨테이너가 모두 자동으로 다시 뜨는 것을 확인했다 (2026-12-02).
