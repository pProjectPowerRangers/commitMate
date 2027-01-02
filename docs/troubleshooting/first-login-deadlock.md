# 동시 첫 로그인 데드락: 없는 행을 FOR UPDATE로 찾을 때

## 1. 문제

방금 가입한 서로 다른 회원들이 동시에 처음 로그인하면 일부가 **500**으로 실패한다.
12/31 사용성 점검에서 발견했다 (MySQL 8.0, 4명 동시 로그인, 12번 중 5번 실패).
가입하면 바로 자동 로그인되므로, 여러 명이 함께 가입하는 시연에서 겪을 수 있다.

## 2. 재현 (MySQL 8.4, 고치기 전)

`FirstLoginDeadlockTest`: 새 회원 4명이 동시에 로그인, 10판.

| 요청 | 성공 | 실패 (CannotAcquireLockException) |
|---|---|---|
| 40 | 11 | **29** |

## 3. 원인

`AuthService.issueRefreshToken()`은 재발급권 행을 `FOR UPDATE`로 찾고, 없으면 INSERT 한다.

1. MySQL 기본 격리 수준(REPEATABLE READ)에서 없는 행을 `FOR UPDATE`로 찾으면, 행 대신 **빈 자리(갭)**를 잠근다.
2. 새 회원은 번호가 가장 커서 모두 맨 끝의 같은 빈 자리를 잠근다. 갭 락은 여럿이 함께 잡을 수 있다.
3. INSERT는 남의 갭 락이 풀려야 한다 → 서로 기다리다 데드락.

`SHOW ENGINE INNODB STATUS` (일부 생략):

```
(1) insert into refresh_token ... user_id 369
    HOLDS: lock_mode X, supremum
    WAITING: lock_mode X insert intention waiting
(2) insert into refresh_token ... user_id 368
    HOLDS: lock_mode X, supremum
    WAITING: lock_mode X insert intention waiting
WE ROLL BACK TRANSACTION (2)
```

기존 `RefreshConcurrencyTest`는 **같은 회원**의 동시 로그인이라 회원 행 잠금에서 줄을 선다. 그래서 이 문제를 잡지 못했다.

## 4. 해결

`login()`만 `READ COMMITTED`로 바꿨다. 이 격리 수준은 없는 행을 찾을 때 빈 자리를 잠그지 않는다.
같은 회원의 동시 로그인은 지금처럼 회원 행 잠금이 막는다.

| 고르지 않은 방법 | 이유 |
|---|---|
| 재발급권 조회의 `FOR UPDATE` 빼기 | REPEATABLE READ에서는 옛 스냅샷을 읽어, 같은 회원의 재발급권을 두 번 INSERT하는 문제(#80)가 돌아온다 |
| 데드락이 나면 재시도 | 데드락은 계속 나고 코드가 늘어난다 |

## 5. 결과 (MySQL 8.4, 고친 뒤)

| 테스트 | 결과 |
|---|---|
| `FirstLoginDeadlockTest` | 40번 중 **40번 성공** |
| `RefreshConcurrencyTest` | 통과 (#80 수정 유지) |

실행: `cd backend` → `./gradlew test --tests "com.commitmate.backend.auth.*"` (로컬 MySQL 3307 필요)