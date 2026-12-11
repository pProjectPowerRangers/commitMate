# 승인 동시성: 다 찼는데 모집 중으로 남는 문제 (C-6, #37)

> 한 줄 요약: 역할별 `@Version`만으로는 "같은 역할 정원 초과"만 막히고, **다른 역할의 마지막 자리가 동시에 채워지면 프로젝트가 마감되지 않았다.**
> 낙관적 락과 비관적 락을 둘 다 구현해 MySQL 8.4에서 10스레드로 비교했고, **비관적 락(프로젝트 행 `FOR UPDATE`) + READ COMMITTED**를 기본값으로 골랐다.

## 1. 문제

### 상황
- 프로젝트: BACKEND 2자리(팀장 포함, 남은 1) + FRONTEND 1자리(남은 1)
- 팀장이 BACKEND 지원자와 FRONTEND 지원자를 거의 동시에 승인 (버튼 두 번 빠르게)

### 기대
- 둘 다 승인 → 모든 역할 정원 참 → 프로젝트 `CLOSED`, 기다리던 다른 지원서는 자동 거절

### 실제 (C-3 코드 그대로)
| DB | 30판 중 "다 찼는데 RECRUITING + 검토 중 남음" |
|---|---|
| H2 | 26판 |
| MySQL 8.4 | 30판 (반복 실행 23~27판) |

### 원인
```
승인 A (BACKEND)                         승인 B (FRONTEND)
역할 읽음: BACKEND 1/2, FRONTEND 0/1     역할 읽음: BACKEND 1/2, FRONTEND 0/1
BACKEND filled 2/2                       FRONTEND filled 1/1
isAllRolesFull()? FRONTEND 0/1 → false   isAllRolesFull()? BACKEND 1/2 → false
커밋                                      커밋
→ 둘 다 "아직 빈자리 있음"으로 판단해서 아무도 close()를 안 부름
```
- 두 트랜잭션은 **서로 다른 역할 행**을 고친다 → 역할의 `@Version`이 부딪히지 않는다.
- `isAllRolesFull()`은 "내가 읽은 시점"의 다른 역할 값을 본다 → 상대방 결과가 안 보인다.

### 참고: 같은 역할이면?
남은 1자리에 같은 역할 2명을 동시 승인하면 `ProjectRole.@Version`이 늦은 쪽을 막는다 (30판 모두 한 명만 승인).
실험으로 `@Version`을 지우고 10스레드 승인을 돌리면 **빈자리 5개에 10명 전원이 승인**됐다 (20판 모두). 충원 수 칸은 갱신 분실로 정원을 안 넘어 보여서, 테스트는 "승인된 사람 수"로 초과를 센다.

## 2. 해결 후보

| | 낙관적 락 (OPTIMISTIC) | 비관적 락 (PESSIMISTIC) |
|---|---|---|
| 방법 | 승인할 때마다 그 프로젝트 **모든 역할**의 버전을 강제로 올림 (`OPTIMISTIC_FORCE_INCREMENT`) → 같은 프로젝트 승인끼리 반드시 충돌 → 늦은 쪽 재시도(최대 3번) | 승인 시작 때 **프로젝트 행 `SELECT ... FOR UPDATE`** → 같은 프로젝트 승인은 한 줄로 서서 차례대로 |
| 장점 | DB 잠금 대기 없음 | 충돌·재시도 없음, 결과가 항상 같음 |
| 단점 | 경쟁이 심하면 재시도도 다 실패 → 사용자에게 409. MySQL에서 역할 행 2개를 서로 다른 순서로 고쳐 **데드락**도 발생(재시도 대상에 포함) | 같은 프로젝트 승인이 몰리면 대기 시간이 늘어남 |
| 코드 | `ApprovalLocker` OPTIMISTIC + `ApplicationService.approve` 재시도 | `ApprovalLocker` PESSIMISTIC |

설정: `application.yml` → `commitmate.approval.lock-mode` (NONE / OPTIMISTIC / PESSIMISTIC)

## 3. 비교 결과 (MySQL 8.4, 10스레드 × 20판 = 요청 200개, 3번 실행)

시나리오: BACKEND 남은 3 + FRONTEND 남은 2 = 빈자리 5개, 지원자 10명을 10스레드가 동시에 승인.
정답: 판마다 정확히 5명 승인, 나머지 5명은 정상 거절(정원 참·모집 마감·자동 거절됨), 프로젝트 CLOSED.

| | NONE (C-3 그대로) | OPTIMISTIC | PESSIMISTIC |
|---|---|---|---|
| 승인 (정답 100) | 40~41 | 97~99 | **100** |
| 락 충돌 409 APPLY_009 (실패율) | 159~160 (80%) | 38~48 (19~24%) | **0 (0%)** |
| 빈자리를 다 못 채운 판 (20판 중) | 20 | 1~2 | **0** |
| 정원 초과 판 | 0 | 0 | 0 |
| 다른 역할 2명 동시 승인 30판 중 마감 누락 | 23~26 | 0 | 0 |
| 응답 시간 평균 / p95 | 44~49ms / 73~75ms | 104~110ms / 162~182ms | **52~60ms / 83~119ms** |
| 전체 소요 (200요청) | 4.6~5.1s | 5.0~5.4s | **3.2~3.8s** |

- 실행: `C6_DB_URL=jdbc:mysql://localhost:3307/commitmate C6_DB_USER=... C6_DB_PW=... ./gradlew test --tests '*.concurrency.*'`
- 환경 변수가 없으면 H2로 돈다 (CI). H2는 격리 수준이 달라 숫자가 조금 다르지만 결론은 같다.
- 테스트: `ApprovalNoLockTest`(기준선, 로그만), `ApprovalOptimisticLockTest`, `ApprovalPessimisticLockTest`

## 4. 선택: 비관적 락

1. **실패율 0%**: 팀장이 누른 승인이 "다른 요청이 먼저 처리됐어요"로 튕기지 않는다. 낙관적 락은 빈자리가 있는데도 20% 정도가 409로 실패했다.
2. **더 빠르다**: 낙관적 락은 실패 → 대기(backoff) → 재시도 비용이 커서 평균 응답이 2배였다.
3. **경쟁 범위가 좁다**: 잠그는 건 "그 프로젝트 행" 하나. 다른 프로젝트 승인은 서로 기다리지 않는다. 승인은 팀장 한 명이 누르는 기능이라 같은 프로젝트에 몰리는 양 자체가 적다.

## 5. 구현하면서 막힌 점

### 5-1. `em.refresh(project, PESSIMISTIC_WRITE)`가 `FOR UPDATE`를 안 붙였다
- 증상: 비관적 락 모드인데 MySQL에서 160건이 낙관적 락 예외 (`update project_role ... where id=? and version=?` 0줄)
- SQL 로그를 세어 보니 프로젝트·역할 refresh는 `FOR UPDATE` 없는 평범한 SELECT였다 (지원서 refresh만 `for update`가 붙음)
- 해결: 잠금은 JPQL 쿼리로 직접 건다 → `select p.id from Project p where p.id = :id` + `setLockMode(PESSIMISTIC_WRITE)`

### 5-2. MySQL REPEATABLE READ에서는 잠금을 기다려도 옛 값이 보인다
- MySQL 기본 격리 수준은 REPEATABLE READ: 트랜잭션에서 **처음 읽은 순간의 스냅샷**을 끝까지 보여 준다
- 승인은 지원서를 먼저 읽고(스냅샷 생성) 그다음 잠금을 기다린다 → 잠금을 얻은 뒤 다시 읽어도 앞사람이 커밋한 충원 수가 안 보인다
- 해결: 승인 트랜잭션만 READ COMMITTED로 연다 (`ApplicationService` 생성자의 `approveTransaction`). 잠금 뒤 `em.refresh`로 프로젝트·역할·지원서를 최신 값으로 다시 읽는다

### 5-3. 낙관적 락 재시도는 트랜잭션 밖에서
- 버전 충돌 예외는 **커밋할 때** 난다 → `@Transactional` 메서드 안에서는 잡을 수 없다
- 해결: `approve()`는 `Propagation.SUPPORTS`로 두고, 시도 한 번을 `TransactionTemplate`으로 감싸서 시도마다 새 트랜잭션을 연다
- 바깥 트랜잭션이 있으면(서비스 테스트) 거기에 합류해서 기존 테스트는 그대로 동작한다

### 5-4. 같은 트랜잭션에서 refresh하면 안 보낸 변경이 사라진다
- 서비스 테스트처럼 한 트랜잭션에서 승인을 두 번 하면, 첫 승인의 변경이 아직 DB에 안 간 상태에서 refresh가 DB 값으로 덮어썼다
- 해결: 잠그기 전에 `em.flush()`

## 6. 승인 말고 프로젝트 수정·마감도 같은 잠금 (B-6 #93 이후)

B-6에서 팀장의 모집글 수정(정원 줄이기)·상태 변경·자정 자동 마감이 생기면서, 승인과 같은 틈이 하나 더 생겼다.

- 상황: BACKEND 1/3, FRONTEND 0/1. 팀장이 BACKEND 정원을 3 → 1로 줄이는 순간, FRONTEND 지원자 승인이 같이 들어온다
- 수정 트랜잭션은 "FRONTEND는 아직 비었네", 승인 트랜잭션은 "BACKEND는 아직 비었네"를 보고 둘 다 마감 안 함
- 서로 다른 역할 행을 고쳐서 `@Version` 충돌도 없다 → **정원은 다 찼는데 모집 중 + 검토 중 지원서 남음**

| | 30판 중 "다 찼는데 모집 중/검토 중 남음" (MySQL 8.4, 3회) |
|---|---|
| 수정 쪽 잠금 없음 | 30판 |
| 수정 쪽도 프로젝트 행 `FOR UPDATE` | 0판, 0판, 0판 |

해결 (`ProjectManageService`, `ProjectRepository`)
- 수정·삭제·상태 변경은 `findByIdForUpdate`로 프로젝트 행을 먼저 잠그고 읽는다. 자정 자동 마감은 `findByStatusAndDeadlineBefore`에 `@Lock(PESSIMISTIC_WRITE)`
- 승인과 같은 이유(5-2)로 `READ COMMITTED`
- 잠금 쿼리는 프로젝트 모듈 안(`ProjectRepository`)에 둔다. 프로젝트 모듈이 application 모듈의 `ApprovalLocker`를 부르면 모듈 규칙(다른 모듈은 Service로)이 깨지고 순환 의존이 생긴다
- 재현 테스트: `ProjectEditApprovalRaceTest`

그래도 충돌이 나면(예: 비관적 락이 아닌 모드) `ProjectController`에서도 500이 아니라 409 `APPLY_009`가 나가도록 `ApplicationExceptionHandler` 범위에 `ProjectController`를 넣었다 (`ApplicationExceptionHandlerScopeTest`).

## 7. 남은 것
- 승인과 **새 지원(apply)** 이 동시에 오면, 마감 직후 들어온 지원서가 검토 중으로 남을 수 있다 (자동 거절 목록을 읽은 뒤에 들어온 경우). 이번 범위 밖, 2주차 자동 마감(B)과 같이 정리
- 응답 시간은 로컬 MySQL(도커) 기준. 배포 서버(EC2 + RDS/컨테이너)에서 다시 재 볼 것
