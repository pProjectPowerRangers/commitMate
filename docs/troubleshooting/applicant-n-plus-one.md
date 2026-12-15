# 지원자 목록 N+1: 지원자 수만큼 늘던 쿼리를 11개로 고정 (C-7, #38)

> 한 줄 요약: 지원자 목록(`GET /api/projects/{id}/applicants`)은 지원자마다 기술·시간대·관심 분야를 따로 읽어서 **지원자 50명이면 쿼리 164개**가 나갔다.
> 사용자+기술+시간대는 `@EntityGraph`(fetch join)로, 관심 분야는 `default_batch_fetch_size`(IN 쿼리)로 묶어 **지원자 수와 상관없이 11개**로 고정했다. MySQL 8.4 기준 50명 평균 응답 **58\~84ms → 15\~20ms**.

## 1. 문제

### 화면이 읽는 것
지원자 카드 한 장에 매칭 점수·기여도·추천 이유가 들어간다. 계산하려면 지원자마다 아래 세 컬렉션이 필요하다.

| 컬렉션 | 엔티티 | 기본 로딩 |
|---|---|---|
| 보유 기술 + 기술 이름 | `User.skills` → `UserSkill.skill` | LAZY |
| 가능 시간대 | `User.timeSlots` (`@ElementCollection`) | LAZY |
| 관심 분야 | `User.interests` (`@ElementCollection`) | LAZY |

### 아무 설정도 없을 때
사용자 목록을 한 번 읽은 뒤, 카드를 만들면서 지원자마다 컬렉션을 하나씩 건드린다 → 지원자 1명당 SELECT가 몇 개씩 더 나간다 (N+1).

## 2. 측정 방법

- 테스트: `ApplicantListQueryCountTest` (`@DataJpaTest`, Hibernate `generate_statistics`)
- 데이터: 프로젝트 1개당 지원자 1·10·50명. 지원자 한 명 = 기술 3개 + 시간대 2개 + 관심 분야 2개
- 쿼리 수: 1차 캐시를 비우고 `ApplicantQueryService.list()` 한 번 호출 → `getPrepareStatementCount()`
- 응답 시간: 모든 프로젝트를 10번씩 미리 호출(워밍업)한 뒤, 30번 호출 평균. 매번 1차 캐시를 비워 DB에서 다시 읽음
- DB: MySQL 8.4 (Docker) / H2. 서비스 메서드 시간이라 HTTP·JSON 직렬화 시간은 빠져 있다
- "개선 전"은 C-4 때부터 두 설정이 들어가 있어서, 측정용으로 **두 설정을 껐다 켜며** 재현했다

| 설정 | `@EntityGraph` (`ApplicantUserRepository.findWithSkillsByIdIn`) | `default_batch_fetch_size` (application.yml) |
|---|---|---|
| 없음 | 주석 처리 | 1 (끔) |
| EntityGraph만 | 있음 | 1 |
| batch만 | 주석 처리 | 100 |
| 둘 다 (현재) | 있음 | 100 |

## 3. 결과 (MySQL 8.4)

### 쿼리 수

| 지원자 수 | 없음 | EntityGraph만 | batch만 | **둘 다 (현재)** |
|---|---|---|---|---|
| 1명 | 17 | 11 | 16 | **11** |
| 10명 | 44 | 20 | 16 | **11** |
| 50명 | **164** | 60 | 16 | **11** |

- 없음: 지원자 1명마다 3개씩 늘어난다 (기술·시간대·관심 분야) → 17 + 3×(N−1)
- EntityGraph만: 기술·시간대는 묶였지만 **관심 분야가 1명마다 1개씩** 남는다 → 11 + (N−1)
- batch만: 늘어나지는 않지만, 사용자·기술·시간대·관심 분야를 따로 읽어서 11보다 5개 많다
- 둘 다: **11개 고정**. H2에서도 숫자가 같다

### 평균 응답 시간 (ms, 같은 조건으로 4번 실행한 범위)

| 지원자 수 | 없음 | 둘 다 (현재) |
|---|---|---|
| 1명 | 13\~19 | 16\~20 |
| 10명 | 23\~44 | 16\~19 |
| 50명 | **58\~84** | **15\~20** |

- 지원자가 1명일 때는 차이가 없다 (쿼리 6개 차이). 늘어날수록 "없음"만 길어진다
- 로컬 Docker MySQL이라 네트워크 왕복이 거의 0이다. 실제 서버(앱과 DB가 다른 컨테이너·호스트)에서는 쿼리 1개당 왕복 시간이 더해져 차이가 더 커진다

## 4. 해결: 무엇을 왜 골랐나

### 현재 11개의 내용 (지원자 50명 기준, 실제 SQL)
| # | 읽는 것 | 묶는 방법 |
|---|---|---|
| 1~4 | 프로젝트, 요구 기술, 프로젝트 시간대, 프로젝트 분야 | 프로젝트 1개라 늘지 않음 |
| 5 | 팀 + 팀원 | join |
| 6 | 팀원 사용자 + 기술 + 기술 이름 + 시간대 | `@EntityGraph` (`id in (...)`) |
| 7 | 팀원 관심 분야 | batch fetch |
| 8 | 요구 기술 이름 | `findAllById` (`id in (...)`) |
| 9 | 지원서 + 지원 역할 | join |
| 10 | 지원자 사용자 + 기술 + 기술 이름 + 시간대 | `@EntityGraph` (`id in (?, ?, … 50개)`) |
| 11 | 지원자 관심 분야 | batch fetch (`user_id in (?, ?, … 50개)`) |

### 왜 관심 분야는 fetch join에 안 넣었나
fetch join은 컬렉션 수만큼 결과 줄을 곱한다. 기술 3 × 시간대 2 × 관심 분야 2 = **사용자 한 명에 12줄**이 오고, 기술이 5개·시간대 3개·관심 분야 3개면 45줄이다. 쿼리 수는 1개 줄지만 DB가 보내는 줄이 많아진다. batch fetch는 쿼리가 1개 더 나가는 대신 줄이 곱해지지 않는다.
(`skills`는 List(bag)라 bag을 2개 이상 fetch join 하면 `MultipleBagFetchException`이 난다. `timeSlots`·`interests`는 Set이라 문법상 가능은 하다.)

### 왜 batch만으로 끝내지 않았나
batch만 써도 늘어나지는 않는다(16개 고정). 하지만 기술·시간대·기술 이름을 각각 IN 쿼리로 읽어서 5개 더 많다. 화면마다 반드시 쓰는 기술·시간대는 fetch join으로 한 번에 읽는 게 낫다고 봤다.

## 5. 다시 생기지 않게
- `ApplicantListQueryCountTest`: 지원자 1·10·50명의 쿼리 수가 모두 같아야 통과 → 누가 `@EntityGraph`를 지우거나 새 LAZY 컬렉션을 카드에 쓰면 테스트가 깨진다
- `ApplicantManageServiceTest`: 지원자 2명·5명 쿼리 수 비교 (C-4, 관심 분야 PR)

## 6. 재현 방법

```bash
# H2 (기본)
cd backend
./gradlew test --tests '*ApplicantListQueryCountTest' -i | grep '\[C-7\]'

# MySQL (로컬 3307)
SPRING_TEST_DATABASE_REPLACE=none \
SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:3307/commitmate \
SPRING_DATASOURCE_USERNAME=commitmate SPRING_DATASOURCE_PASSWORD=<비밀번호> \
./gradlew test --tests '*ApplicantListQueryCountTest' -i | grep '\[C-7\]'

# "개선 전" 재현: ApplicantUserRepository의 @EntityGraph 줄을 주석 처리하고
SPRING_APPLICATION_JSON='{"spring.jpa.properties.hibernate.default_batch_fetch_size":1}' \
./gradlew test --tests '*ApplicantListQueryCountTest' -i | grep '\[C-7\]'
# → 1·10·50명 쿼리 수가 달라서 테스트가 실패하는 게 정상 (실패 전에 숫자를 먼저 출력함)
```
