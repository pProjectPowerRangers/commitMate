# 협업 온도·팀원 평가 API (B-8)

> 작성 B(태준) · 2026-12-15 · 관련 이슈 #34 · 규칙은 상세 설계 4장

## 1. 공통

- 모두 인증 필요 (JWT). 요청자는 토큰 속 회원 번호
- 시각은 ISO-8601 `+09:00`
- 에러 모양은 다른 API와 같음: `{ "code": "REVIEW_001", "message": "..." }`

### 온도 규칙

| 사건 | 온도 변화 |
|---|---|
| 칭찬 키워드 1개 | +0.1 (평가 1건당 최대 +0.3) |
| 아쉬움 키워드 1개 | −0.2 (평가 1건당 최대 −0.6) |
| 프로젝트를 완료까지 함께함 (팀장 포함 전원) | +0.2 |
| 진행 중인 프로젝트에서 팀을 나감 | −1.0 (팀 나가기 기능이 아직 없어서 미연결) |

- 모두 36.5℃에서 시작, 0~99℃ 사이로 자름. 소수 첫째 자리까지
- 온도는 `users.temperature`에 현재 값으로 저장하고, `UPDATE ... SET temperature = temperature + ?`로 DB에서 더한다 (동시 평가에도 안 사라짐)
- 협업 온도는 매칭 점수에 넣지 않는다. 프로필·지원자 카드·지원자 상세에 표시만

### 평가 규칙

- 프로젝트가 **완료(COMPLETED)된 뒤 14일 안**에만
- **같은 팀**이었던 사람끼리, 팀에서 **7일 이상 함께한** 사이만 (늦게 들어온 사람의 합류 시각 ~ 완료 시각)
- 상대 한 명당 한 번, 자기 자신은 불가. 제출 후 수정·삭제 불가 (`(project, reviewer, reviewee)` 유니크)
- 칭찬·아쉬움 각각 0~3개, 합쳐서 1개 이상
- 칭찬은 프로필에 키워드별 횟수 공개, 아쉬움은 **본인에게만** 횟수 공개 (누가 줬는지는 비공개)

## 2. 평가하기 `POST /api/projects/{projectId}/reviews`

```json
{ "revieweeId": 7, "praises": ["FINISHES_TASKS", "CLEAN_CODE"], "regrets": [] }
```

`201` 응답

```json
{
  "reviewId": 10, "projectId": 3, "revieweeId": 7,
  "praises": [{ "code": "FINISHES_TASKS", "label": "맡은 일을 끝까지 해요" }, { "code": "CLEAN_CODE", "label": "코드가 깔끔하고 읽기 쉬워요" }],
  "regrets": []
}
```

바뀐 온도는 내려 주지 않는다 (상대 온도 변화로 다른 사람의 평가를 역산하지 못하게).

| 상태 | code | 언제 |
|---|---|---|
| 400 | `COMMON_001` | `revieweeId` 없음, 없는 키워드 이름 |
| 400 | `REVIEW_004` | 자기 자신 |
| 400 | `REVIEW_005` | 키워드 0개 |
| 400 | `REVIEW_006` | 칭찬 또는 아쉬움이 3개 초과 |
| 400 | `REVIEW_007` | 상대가 이 프로젝트 팀원이 아님 |
| 403 | `REVIEW_003` | 내가 이 프로젝트 팀원이 아님 |
| 404 | `PROJECT_001` | 프로젝트 없음 |
| 409 | `REVIEW_001` | 완료 전이거나 완료 후 14일 지남 |
| 409 | `REVIEW_008` | 함께한 기간 7일 미만 |
| 409 | `REVIEW_002` | 이미 평가함 (동시에 두 번 눌러도 1건만 저장) |

## 3. 평가할 팀원 목록 `GET /api/projects/{projectId}/reviews/targets`

평가하기 화면용. 나를 뺀 팀원(팀장 포함)과 각자 상태. 팀원이 아니면 403 `REVIEW_003`.

| 필드 | 타입 | 설명 |
|---|---|---|
| `projectId` · `projectTitle` | number · string | |
| `open` | boolean | 지금 평가 기간인지 |
| `completedAt` · `reviewDeadline` | string \| null | 완료 시각, 평가 마감(완료 + 14일). 완료 전이면 null |
| `targets[].userId` · `name` · `role` · `leader` | | |
| `targets[].status` | `REVIEWABLE` \| `REVIEWED` \| `TOO_SHORT` \| `CLOSED` | 평가 가능 · 이미 평가 · 함께한 기간 7일 미만 · 기간 아님 |

## 4. 마이페이지 평가할 팀원 `GET /api/users/me/review-requests`

평가 기간 안이고 아직 평가할 팀원이 남은 완료 프로젝트. 마감이 가까운 순. 없으면 `[]`.

```json
[{ "projectId": 11, "projectTitle": "스터디 출석 체크 봇", "reviewDeadline": "2026-12-26T18:00:00+09:00", "remaining": 2 }]
```

## 5. 프로필 온도 `GET /api/users/{userId}/temperature`

| 필드 | 타입 | 설명 |
|---|---|---|
| `temperature` | number | 0.0~99.0 |
| `reviewCount` | number | 받은 평가 수 |
| `fewReviews` | boolean | 받은 평가 3건 미만 → 화면에 "아직 협업 기록이 적어요" |
| `completedProjectCount` | number | 완료까지 함께한 프로젝트 수 |
| `topPraises[]` | `{ code, label, count }` | 받은 칭찬 상위 3개 (횟수 같으면 이름순) |
| `regrets` | `{ code, label, count }[]` \| null | 받은 아쉬움 횟수. **본인 프로필일 때만**, 남의 프로필이면 null |

없는 회원이면 404 `USER_003`.

## 6. 키워드 목록 `GET /api/reviews/keywords`

평가 화면의 선택지. `praises[]`: `{ code, label, group }` (group = `ATTITUDE` 협업 태도 · `SKILL` 기술 역량), `regrets[]`: `{ code, label }`, `maxPerKind`: 3.

## 7. 시연 데이터 (`ReviewDataInitializer`)

사용자 시드 계정을 팀원으로 써서 프로젝트 2개를 더 넣는다 (사용자 수는 그대로).

| 프로젝트 | 상태 | 팀 | 보여 줄 것 |
|---|---|---|---|
| 스터디 출석 체크 봇 | 3일 전 완료, 평가 5건 | 황태준(demo-b, 팀장) · 도우주(demo-a) · 김민서(user01) · 이준호(user02) | 황태준 37.3℃(평가 3건), 도우주 37.0℃(1건 → "기록이 적어요"). 도우주로 로그인하면 김민서·이준호를 바로 평가할 수 있음. 지원자 탭에서 demo-a·demo-b 카드에 온도가 보임 |
| 자취생 장보기 가계부 | 진행 중, 10일 전 합류 | 박서윤(user03, 팀장) · 정하준(user04) · 최유진(user05) | 박서윤으로 "완료" → 전원 +0.2 → 서로 평가 → 온도 변화 |

## 8. 아직 안 된 것

- 완료 시 "평가 요청 알림": 알림 기능(D-9)이 생기면 `ProjectCompletedEvent`를 `AFTER_COMMIT`으로 받아서 보내면 된다
- 팀 나가기(−1.0): 팀 나가기 기능이 아직 없음. 생기면 `UserService.adjustTemperature(userId, ReviewRules.LEAVE_PENALTY, false)`를 부른다
- 프로필의 "Workspace에서 완료한 할 일 수": 할 일 기능이 협업 공간(링크·출석·모임 시간)으로 바뀌어 없음
