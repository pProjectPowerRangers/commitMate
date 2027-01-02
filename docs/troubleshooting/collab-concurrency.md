# 협업 공간 동시성: 처음 저장 500, 할 일 덮어쓰기

## 1. 문제

| # | 증상 | 어디서 | 원인 |
|---|---|---|---|
| 1 | 같은 요청을 거의 동시에 보내면 일부가 **500** | 출석 `checkIn()`, 가능 시간 `updateMyAvailability()`, 모임 시간 `chooseMeetingTime()`, 진행 단계 `updateProgress()` | "없으면 만들고 있으면 고친다"(`findBy… → orElseGet(save)`). 행이 없을 때 두 요청이 둘 다 "없음"을 보고 INSERT → 유니크 제약이 한쪽을 막고(`DataIntegrityViolationException`), 그 예외를 아무도 처리하지 않음 |
| 2 | 할 일을 두 사람이 고치면 먼저 저장한 사람의 수정이 **오류 없이 사라짐** | `editTask()` | 수정은 제목·담당자·마감일을 통째로 덮어쓴다. 누가 그 사이 고쳤는지 확인하지 않음 (`TeamTask`에 version 없음) |

출석 버튼 두 번 클릭, 팀장이 탭 두 개에서 저장하기 같은 평범한 상황에서 생긴다.

## 2. 재현 (MySQL 8.4, 고치기 전)

`CollabFirstSaveRaceTest`: 8개 스레드가 출발선(CountDownLatch)에서 기다렸다가 동시에 요청, 20판.

| 대상 | 요청 | 성공 | 500 (DataIntegrityViolationException) |
|---|---|---|---|
| 진행 단계 | 160 | 20 | **140** |
| 모임 시간 | 160 | 21 | **139** |
| 출석 | 160 | 33 | **127** |
| 가능 시간 | 160 | 41 | **119** |

할 일 덮어쓰기: 팀장이 담당자·마감일을 정해 저장 → 팀원이 옛 화면 그대로 제목만 고쳐 저장 → 최종 담당자·마감일 `null` (팀장 수정이 사라짐, 오류 없음).

## 3. 해결

### 3-1. 처음 저장 경합 → 한 번 다시 하기 (`WorkspaceService.retryFirstSave()`)

- 트랜잭션을 `TransactionTemplate`으로 직접 열고, 유니크 위반이 나면 **새 트랜잭션으로 한 번 더** 실행한다.
- 두 번째 실행은 먼저 들어간 행을 보고 "있으면 고친다" 길로 간다 → 사용자에겐 그냥 성공 (두 번 누른 것과 같은 결과).
- 같은 트랜잭션 안에서 다시 읽을 수는 없다: 예외가 난 트랜잭션은 롤백만 가능하다. 그래서 메서드는 `@Transactional(propagation = SUPPORTS)`이고 트랜잭션은 템플릿이 연다 (C-6 `ApplicationService.approve()`와 같은 방식).
- 고르지 않은 방법

| 방법 | 안 고른 이유 |
|---|---|
| 409로 돌려주기 (지원서 중복 `APPLY_005`처럼) | 출석 두 번 클릭은 사용자 잘못이 아니다. 결과가 같으니 성공이 맞다 |
| 프로젝트 행 비관적 락 (C-6처럼 `FOR UPDATE`) | 처음 한 번만 겹치는 문제에 매 요청 잠금은 과하다. 다른 모듈(project) 파일도 고쳐야 한다 |
| `INSERT … ON DUPLICATE KEY UPDATE` | MySQL 전용 SQL이라 H2 테스트와 다르게 동작한다 |

### 3-2. 할 일 덮어쓰기 → 낙관적 락 (`TeamTask.version`)

겹침이 두 종류라 두 단계로 막는다.

| 겹침 | 시간 차 | 막는 곳 |
|---|---|---|
| 화면을 연 뒤 남이 고침 | 몇 초~몇 분 | `TeamTask.checkVersion()`: 화면이 보낸 `version` ≠ 지금 `version`이면 409 |
| 같은 순간에 겹침 | 몇 ms | `@Version`: UPDATE·DELETE에 `where version = ?`가 붙어 늦은 쪽이 0행 → `flushTask()`가 409로 바꿈 |

- **`@Version`만으로는 1번을 못 막는다.** HTTP 요청마다 할 일을 새로 읽으니, 늦게 온 요청도 최신 version을 읽고 통과한다. 그래서 화면이 받은 version을 요청에 실어 보내고 직접 비교한다.
- `flushTask()`: 충돌이 커밋 때(서비스 밖) 나면 공통 핸들러의 `Exception` 그물에 걸려 500이 된다. 서비스 안에서 `flush()`해 `CollabException(COLLAB_013)`으로 바꾼다. 덤으로 응답에 올라간 version이 담긴다. (C의 `ApplicationExceptionHandler`는 application·project 패키지에만 걸려 여기엔 안 쓰인다)
- 상태 바꾸기(← → 버튼)·삭제는 version을 받지 않는다: 한 번 누르는 동작이라 덮어써도 잃는 내용이 없다. 같은 순간 겹침만 409.
- `long version` + `NOT NULL`: `ddl-auto: update`가 이미 행이 있는 테이블에 컬럼을 더할 때 기존 행이 0으로 채워진다 (MySQL에서 확인). `Long`이면 기존 행이 `null`로 남아 그 행은 수정이 안 될 수 있다.
- 프론트 `TasksTab`: 수정 창을 연 순간의 version을 붙잡아 두고 보낸다. 409면 안내 토스트(공통 처리)와 함께 창을 닫고 목록을 새로 불러온다.

## 4. 결과 (MySQL 8.4, 고친 뒤)

| 테스트 | 요청 | 결과 |
|---|---|---|
| 처음 저장 4곳 (각 20판 × 8스레드) | 각 160 | **160 성공, 500 0**, 행은 판마다 1개 |
| 옛 화면으로 저장 | 1 | 409 COLLAB_013, 먼저 저장한 사람의 담당자·마감일 유지 |
| 같은 version으로 동시 수정 | 160 | 판마다 정확히 1명 성공(20), 나머지 409(140), 500 0 |
| 상태 동시 변경 | 160 | 성공 86, 409 74, 500 0 (이미 같은 상태면 UPDATE 없이 성공) |
| 수정 ↔ 삭제 동시 | 160 | 성공 24, 409 123, 404 13, 500 0 |

실행: `COLLAB_DB_URL=jdbc:mysql://localhost:3307/commitmate COLLAB_DB_USER=… COLLAB_DB_PW=… ./gradlew test --tests 'com.commitmate.backend.collab.concurrency.*'` (환경 변수가 없으면 H2)

## 5. 한계

- 상태 변경도 version을 올리므로, A가 수정 창을 연 사이 B가 카드를 옮기면 A의 저장은 409가 된다 (서로 다른 칸이어도). 안전한 쪽을 골랐다.
- 이후 모임이 팀마다 여러 개가 되면서 `chooseMeetingTime()`은 `TeamMeetingService.create()`로 바뀌었다. 덮어쓰기가 아니라 추가라서, 같은 요청이 겹치면 하나만 성공하고 나머지는 `409 COLLAB_016`이다 (500 없음).
- 진행 단계·모임 시간은 처음 저장만 고쳤다. 이미 행이 있을 때 팀장 탭 두 개의 저장은 지금처럼 나중 저장이 이긴다 (팀장 한 명만 고치는 값이라 남겨 둠).
