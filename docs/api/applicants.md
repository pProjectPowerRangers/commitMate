# 지원자 API 응답 명세 초안 v0.1 (C-4 → D, C-5)

> 작성 C(seoyeon) · 2026-11-28 · 상태: **초안, 월요일(11/30) D와 합의**
> 계산 근거: [docs/matching/scoring-rules.md](../matching/scoring-rules.md) · 팀 전체 현황은 [balance.md](balance.md)
> 목 데이터: [mock/applicants-sample.json](mock/applicants-sample.json), [mock/applicant-detail-sample.json](mock/applicant-detail-sample.json)

## 0. 화면과 API 나누기 (PR #50 D 코멘트 반영)

| 화면 | 보여주는 것 | API |
|---|---|---|
| 지원자 목록 (지원자 탭의 카드 한 줄씩) | 매칭 점수, 기여도 숫자, 기술 요약 태그(`summary`), 배지 | `GET /api/projects/{projectId}/applicants` |
| 지원자 상세 (카드 클릭) | 위 내용 + 동기, 점수 내역, 커버리지 전/후, 기술별 3색 역량 막대, 추천 이유 문장 | `GET /api/projects/{projectId}/applicants/{applicationId}` |

목록에는 그래프를 넣지 않음. 커버리지 전/후는 기여도와 같은 정보라 상세에서만 풀어서 보여줌.

공통: 인증 필요(JWT), **팀장 전용**. 숫자는 화면 표시용 정수(HALF_UP), 정렬은 서버가 반올림 전 값으로 끝내서 내려줌.

## 1. 지원자 목록

`GET /api/projects/{projectId}/applicants?sort=contribution&status=PENDING`

| 파라미터 | 값 | 기본 |
|---|---|---|
| `sort` | `contribution` \| `match` \| `date` | `contribution` |
| `status` | `PENDING` \| `APPROVED` \| `REJECTED` | `PENDING` |

정렬 규칙 (계산 규칙 결정 6):
- `contribution`: 기여도 desc → 매칭 점수 desc → 지원일 asc. **팀 커버리지 100이면 기여도가 없으니 `match`와 같은 순서**
- `match`: 매칭 점수 desc → 지원일 asc
- `date`: 지원일 asc (먼저 지원한 사람 위)

**`status`가 `PENDING`이 아닐 때** (PR #50 B 코멘트): 승인된 사람은 이미 팀(T)에 들어가 있어서 "합류하면"을 계산할 수 없고, 거절된 사람도 같은 규칙으로 맞춤.
- `contribution`·상세 `coverage`·`skills[].effect` = `null`, `summary.requiredHave[].fills` = `false` (화면은 해당 영역 숨김)
- `matchScore`·`summary`의 보유/미보유·`slotMatch`는 그대로 계산
- `sort=contribution`이면 `match`와 같은 순서
- 승인 당시 값 보관은 MVP 제외 (저장 컬럼이 필요함)

### 응답 200

| 필드 | 타입 | 설명 |
|---|---|---|
| `projectId` | number | |
| `sort` · `status` | string | 실제 적용된 값 |
| `teamCoverage.score` | number (0~100) | 현재 팀 커버리지 |
| `teamCoverage.fullyCovered` | boolean | true면 카드에 "요구 기술을 모두 충족한 팀" 안내 |
| `applicants[]` | array | 서버가 정렬해서 내려줌. 지원자가 없으면 빈 배열 |
| `applicants[].applicationId` | number | 상세 조회·승인·거절에 사용 |
| `applicants[].applicant` | object | `userId`, `nickname`, `temperature` (협업 온도 0~99℃, B-8. 카드에 작게 표시, 매칭 점수엔 안 넣음. 사용자 정보가 없으면 null), `reviewCount` (받은 평가 수. 온도 옆에 "(평가 N건)"으로 표시. 사용자 정보가 없으면 null), `weeklyHours` (주당 가능 시간. 카드에 "주 N시간"으로 표시. 안 채웠으면 null) |
| `applicants[].role` | object | `roleId`, `code`(`BACKEND` 같은 역할 enum 값, #71에서 추가), `name`(화면용 한국어) (지원한 역할) |
| `applicants[].status` | `PENDING` \| `APPROVED` \| `REJECTED` | |
| `applicants[].appliedAt` | string (ISO-8601, +09:00) | |
| `applicants[].matchScore` | number (0~100) | |
| `applicants[].contribution` | number (0~100) \| **null** | 팀 커버리지 100이거나 `PENDING`이 아니면 null |
| `applicants[].summary.requiredHave[]` | array | 필수 기술 중 지원자 레벨 ≥ 요구 레벨인 것. `name`, `fills`(boolean: 상세 `effect`가 `FILLS`면 true → 화면 **볼드**) |
| `applicants[].summary.requiredMissing[]` | string[] | 필수 기술 중 지원자 레벨 < 요구 레벨인 것 (미보유 포함), 기술 이름 |
| `applicants[].summary.slotMatch` | boolean | 선호 시간대가 프로젝트와 하나라도 겹치면 true |
| `applicants[].badges[]` | string[] | 아래 배지 표 |

**목록에는 추천 이유 문장(`reasons`)을 넣지 않음** (PR #50 D 코멘트). 점수 아래 문장이 길면 눈에 안 들어오고 배지와 같은 말이 반복돼서, 목록은 `summary`로 3칸 태그(`필수 보유: React(볼드)` · `시간대 일치` · `필수 미보유: Spring Boot`)를 그리고 문장 이유는 상세에서만 보여줌. 태그 순서는 `skills[]`와 같은 기술 정렬, 많으면 프론트에서 접기(예: "+2").

### 배지

| 값 | 뜻 | 화면 예시 |
|---|---|---|
| `COVERED_BY_TEAM` | 지원자가 필수 기술을 안 가졌지만 팀이 이미 충족 | "팀이 충족 중" |
| `ROLE_FULL` | 지원한 역할 정원이 이미 참 (점수는 계산함) | "정원 초과" |

## 2. 지원자 상세

`GET /api/projects/{projectId}/applicants/{applicationId}`

목록 한 줄의 필드(같은 경로, 최상위 `matchScore` 포함)에 아래가 추가됨.

| 필드 | 타입 | 설명 |
|---|---|---|
| `role.remaining` | number | 그 역할 남은 자리 |
| `applicant.temperature` | number \| null | 협업 온도(B-8). 상세 상단에 **크게** 표시, 매칭 점수엔 안 넣음. 0.0~99.0, 소수 첫째 자리까지, 처음 36.5 ([reviews.md](reviews.md)). 사용자 정보가 없으면 null |
| `applicant.reviewCount` | number \| null | 받은 평가 수. 온도 옆에 "(평가 N건)"으로 표시해 기본값 36.5와 좋은 평가를 구분한다(12/19 사용자 테스트 반영). 사용자 정보가 없으면 null |
| `applicant.weeklyHours` | number \| null | 주당 가능 시간(1~40). 안 채웠으면 null (12/19 사용자 테스트 반영) |
| `applicant.githubUrl`, `applicant.portfolioUrl` | string \| null | 작업 이력 링크. `https://`로 시작할 때만 화면에서 링크로 만든다. 안 채웠으면 null |
| `applicant.collabGoal` | `COMPLETE` \| `PORTFOLIO` \| `AWARD` \| null | 팀 프로젝트 목표(학점·완주 / 포트폴리오·고도화 / 공모전·수상). 표시만, 점수엔 안 넣음 |
| `applicant.meetingStyle` | `OFFLINE` \| `ONLINE` \| `HYBRID` \| null | 선호 회의 방식(대면 / 비대면 / 둘 다). 표시만, 점수엔 안 넣음 |
| `motivation` | string | 지원 동기 (500자 이내) |
| `scores` | object | 매칭 점수 내역 `skill`, `interest`, `availability` (모두 0~100). 합친 값은 최상위 `matchScore` |
| `coverage.before` · `coverage.after` | number (0~100) \| null | 지금 팀 커버리지 → 이 사람이 합류하면. 팀 100이면 둘 다 100, `PENDING`이 아니면 `coverage` 자체가 null |
| `skills[]` | array | 프로젝트 요구 기술별 비교. 정렬은 balance와 같음(필수 먼저 → 부족한 것 먼저 → 이름) |
| `skills[].skillId` · `name` · `importance` · `requiredLevel` | | balance와 같은 뜻 |
| `skills[].applicantLevel` | number (0~4) | 지원자 레벨, 없으면 0 |
| `skills[].teamMaxLevel` | number (0~4) | 지금 팀 최고 레벨 |
| `skills[].effect` | `FILLS` \| `ALREADY_COVERED` \| `NO_GAIN` \| null | **3색 역량 막대 색**. 아래 규칙, `PENDING`이 아니면 null |
| `extraSkills[]` | array | 프로젝트가 요구하지 않은 지원자 보유 기술 (`name`, `level`). 표시만, 점수 미반영 |
| `reasons[]` | string[] | 추천 이유 문장 전부 (상세에서만). 나중에 Bedrock 추천 이유로 바꿀 자리 |

`effect` 규칙 (서버가 계산):
1. 팀이 이미 요구 레벨 이상 (`teamMaxLevel ≥ requiredLevel`) → `ALREADY_COVERED`
2. 아니고, 지원자가 팀보다 높음 (`applicantLevel > teamMaxLevel`) → `FILLS` (팀 레벨이 올라감)
3. 그 외 → `NO_GAIN` (팀도 부족한데 이 사람도 못 채움)

예: 요구 2일 때 팀 3·지원자 4 → ALREADY_COVERED, 팀 0·지원자 2 → FILLS, 팀 1·지원자 1 → NO_GAIN

## 3. 에러

| 상태 | code | 언제 |
|---|---|---|
| 400 | `APPLY_015` (INVALID_SORT) · `APPLY_016` (INVALID_STATUS) | 쿼리 값이 목록에 없음 (`status=CANCELED`도 400. 취소된 지원서는 팀장에게 안 보여 줌) |
| 401 | `AUTH_001` | 토큰 없음·만료 (#68 인증) |
| 403 | `APPLY_014` | 팀장이 아님 (C-3 승인·거절과 같은 코드, 메시지만 "팀장만 지원자 목록을 볼 수 있습니다." 등으로 다름) |
| 404 | `PROJECT_001` · `APPLY_001` | 프로젝트·지원서 없음, 지원서가 그 프로젝트 것이 아님, 또는 취소된 지원서 |

에러 본문 형식은 A의 공통 에러 응답(`{ "code", "message" }` 예정)을 따름.

## 4. 예시 (계산 규칙 예시표와 같은 숫자)

팀장(Java 3, Spring Boot 3), 요구 Java·Spring Boot·React 필수 r2, Docker 우대 r2 → 팀 커버리지 60.

| 지원자 | 매칭 | 기여도 | 커버리지 전 → 후 | 목록 태그 (`summary`) | 배지 |
|---|---|---|---|---|---|
| B (React 3, Java 1, Docker 2) | 47 | 100 | 60 → 100 | 보유 **React** · 시간대 일치 · 미보유 Java, Spring Boot | 팀이 충족 중 |
| A (Java 4, Spring Boot 4, Docker 1) | 79 | 13 | 60 → 65 | 보유 Java, Spring Boot · 시간대 일치 · 미보유 React | 없음 |

기여도순이면 B가 위, 매칭순이면 A가 위.

## 5. D에게 확인받을 것 ❓

1. ~~목록 카드 추천 이유를 최대 2개로 자를지~~ → **결정(11/28)**: 목록은 문장 대신 `summary` 태그, 문장 이유는 상세로 이동, `MISSING_REQUIRED` 배지는 `requiredMissing`과 겹쳐서 삭제
2. ~~페이지네이션이 필요한지~~ → **결정(11/30)**: MVP는 없음. 프로젝트당 지원자가 적고 팀장이 아래까지 잘 안 내려감(D 의견)
3. ~~상세 화면에 협업 온도(B)도 보여줄지~~ → **결정(11/30)**: 상세 상단에 크게, `applicant.temperature` 추가 (매칭 점수엔 안 넣음)

## 6. 다음 단계 (Sprint 2, P1) — D 인터뷰 의견

- 기술 체크박스 필터: `GET /api/projects/{projectId}/applicants?skillIds=3,7`
    - `applicants[].passesFilter`: boolean. 체크한 기술을 전부 요구 레벨 이상 가지면 true (점수 없이 통과/미달만)
    - 정렬: 통과한 사람 먼저(기존 `sort` 그대로) → 미달은 맨 아래, 화면은 회색
    - `skillIds`가 없으면 `passesFilter` 생략
- 미달자 일괄 거절: MVP 제외 (거절 API를 여러 명용으로 새로 만들어야 함)
- 비슷한 기술 추천(요구 안 한 기술 활용): AI 임베딩 매칭 도입 때 검토