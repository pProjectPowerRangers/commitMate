# 협업 공간 API

로그인 필요. 그 프로젝트 팀의 팀원(팀장 포함)만 쓸 수 있고, 아니면 `403 COLLAB_001`.
사용자는 토큰으로 정해진다. 날짜·시각은 서울 기준.

| 메서드 | 주소 | 설명 | 성공 |
| --- | --- | --- | --- |
| GET | `/api/workspaces` | 내 협업 공간 목록. 팀원이 2명 이상인 팀만, 최근 합류 먼저 | 200 |
| GET | `/api/workspaces/{projectId}` | 한눈에 보기: 팀원·링크·링크 카테고리·모임 시간·이번 주 출석·진행 단계·할 일 | 200 |
| POST | `/api/workspaces/{projectId}/links` | 링크 추가 `{title, url, categoryId}` (팀원 누구나) | 201 |
| PUT | `/api/workspaces/{projectId}/links/{linkId}` | 링크 수정 `{title, url, categoryId}` (팀원 누구나) | 200 |
| DELETE | `/api/workspaces/{projectId}/links/{linkId}` | 링크 삭제 (팀원 누구나) | 204 |
| POST | `/api/workspaces/{projectId}/link-categories` | 링크 카테고리 만들기 `{name}` (팀원 누구나) | 201 |
| PUT | `/api/workspaces/{projectId}/link-categories/{categoryId}` | 카테고리 이름 바꾸기 `{name}` (팀원 누구나) | 200 |
| DELETE | `/api/workspaces/{projectId}/link-categories/{categoryId}` | 카테고리 삭제 (팀원 누구나) | 204 |
| POST | `/api/workspaces/{projectId}/attendance` | 오늘 체크인. 이미 했으면 그 기록을 그대로 | 200 |
| GET | `/api/workspaces/{projectId}/availability` | 팀원 전원의 가능 시간 (안 적었으면 `slots: null`) | 200 |
| PUT | `/api/workspaces/{projectId}/availability/me` | 내 가능 시간 저장 `{slots}` | 204 |
| POST | `/api/workspaces/{projectId}/meetings` | 모임 추가 `{firstDate, startHour, endHour, weekly}` (팀장만) | 201 |
| DELETE | `/api/workspaces/{projectId}/meetings/{meetingId}` | 앞으로 모두 삭제, `?skipDate=2027-01-12`를 붙이면 그날만 삭제 (팀장만) | 204 |
| PUT | `/api/workspaces/{projectId}/progress` | 진행 단계 저장 `{stages, currentIndex}` (팀장만) | 200 |
| POST | `/api/workspaces/{projectId}/tasks` | 할 일 만들기 `{title, assigneeId, dueDate}` (팀원 누구나) | 201 |
| PUT | `/api/workspaces/{projectId}/tasks/{taskId}` | 할 일 수정 `{title, assigneeId, dueDate, version}` (팀원 누구나, 상태는 그대로) | 200 |
| PATCH | `/api/workspaces/{projectId}/tasks/{taskId}` | 할 일 상태 바꾸기 `{status}` (팀원 누구나) | 200 |
| DELETE | `/api/workspaces/{projectId}/tasks/{taskId}` | 할 일 삭제 (팀원 누구나) | 204 |

## 링크 카테고리

카테고리 이름은 팀이 직접 정한다. 한눈에 보기 응답의 `linkCategories`는 만든 순서의 `[{ "id": 5, "name": "개발" }]`이고, 링크는 `categoryId`로 가리킨다.

- `categoryId: null`은 "미분류"다. 카테고리가 생기기 전에 추가한 링크도 미분류로 보인다.
- 카테고리를 삭제해도 안의 링크는 지우지 않고 미분류로 옮긴다. 링크를 잃는 것보다 다시 나누는 편이 낫다.
- 이름은 20자까지, 팀 안에서 중복 불가(대소문자 무시). "미분류"도 쓸 수 없다 → `409 COLLAB_019`.
- 접고 펼친 상태는 사람마다 다르므로 서버에 저장하지 않고 브라우저에만 기억한다.

## 가능 시간 slots

`'0'`/`'1'`로 된 105글자. 요일 7개(월=0) × 9~23시 15칸, 칸 번호 = `요일 × 15 + (시 − 9)`.
한 칸은 그 시각부터 1시간이다 (23시 칸 = 23:00~24:00). 매주 반복.

## 모임 시간

팀마다 여러 개를 둘 수 있고, 계속 매주 하는 모임의 개수가 "주 N회"다. 팀장이 추천 시간(2시간 연속으로 많이 겹치는 순, 화면에서 계산)을
누르거나 팀 겹침 표에서 직접 끌어서 고른다.

```json
{ "id": 4, "dayOfWeek": 3, "startHour": 19, "endHour": 21,
  "startsOn": "2027-01-14", "endsOn": null, "nextDate": "2027-01-14", "attendeeIds": [7, 9] }
```

- `startsOn` ~ `endsOn` 사이 같은 요일에 매주 모인다. `endsOn`이 `null`이면 계속, `startsOn`과 같으면 한 번만.
- `nextDate`: 아직 안 끝난 가장 가까운 모임 날짜. `null`이면 남은 모임이 없는 지난 기록이다.
  한눈에 보기 응답은 달력에 쓰려고 지난 기록까지, 목록 응답은 남은 모임만 준다.
- `attendeeIds`는 지금 가능 시간 기준으로 그 시간이 모두 되는 팀원이다 (조회할 때 계산).

**이미 끝난 모임은 지우지 않는다.** 시간을 덮어쓰거나 통째로 지우면 지난달 달력까지 바뀌어 실제로 모인 기록과 달라진다.
그래서 삭제하면 행을 지우지 않고 `endsOn`으로 끝낸다 (한 번도 안 한 모임만 지운다). 시간을 바꾸는 API는 따로 없고, 삭제하고 새로 추가한다.

- 추가: `weekly: true`면 매주, `false`면 `firstDate` 한 번만.
- 같은 요일에 바로 이어지게 추가하면(18~20시 + 20~22시) 한 모임으로 합친다. 둘 다 매주이거나 같은 날 한 번만일 때만이고, 합쳐지기 전 날짜는 원래 시간으로 남는다.
- 삭제: `skipDate`가 없으면 앞으로 모두, 있으면 그날만 (다음 주부터는 그대로). 이미 끝났거나 모임이 없는 날이면 `400 COLLAB_014`.
- `firstDate`는 첫 모임 날짜이고 요일도 여기서 정해진다. 아직 시작하지 않은 시각이어야 하고, 이번 주나 다음 주, 프로젝트 기간 안이어야 한다
  (시작 전 프로젝트는 시작하는 주가 기준). 아니면 `400 COLLAB_014`.
- 시간은 `[startHour, endHour)`, 9~24시 안에서 1시간 이상. 이미 정한 모임과 겹치면 `409 COLLAB_016`.
- 예전 테이블(`team_meeting_time`, 팀마다 하나)의 시간은 서버가 켜질 때 프로젝트 시작일부터 매주 하는 모임으로 옮긴다.

## 진행 단계 (F14)

한눈에 보기 응답의 `progress`는 `{ "stages": [...], "currentIndex": 0 }`이다.
`stages`는 단계 이름 목록(순서대로), `currentIndex`는 지금 단계 번호(0부터)다. 지금 번호보다 앞의 단계는 끝난 것으로 보여 준다.

- 저장한 적 없는 팀은 기본 6단계 `["기획·분석", "설계", "디자인", "개발", "테스트·배포", "완료"]`, `currentIndex: 0`.
- 팀장만 저장한다. 이름 바꾸기·추가·삭제·지금 단계 옮기기를 모두 **목록 전체를 다시 보내는 방식**으로 한다.
- 규칙: 단계 2~10개, 이름은 앞뒤 공백을 뺀 1~20자, `currentIndex`는 `0 ~ 개수 − 1`. 어기면 `400 COLLAB_009`.
- 응답은 저장된 `progress` (이름은 공백을 뺀 값).

```json
PUT /api/workspaces/12/progress
{ "stages": ["기획·분석", "설계", "개발", "완료"], "currentIndex": 2 }
```

## 할 일 (F9)

한눈에 보기 응답의 `tasks`는 만든 순서의 목록이다.

```json
{ "id": 3, "title": "로그인 API", "assigneeId": 7, "dueDate": "2026-12-20", "status": "IN_PROGRESS", "createdBy": 5, "version": 2 }
```

- `status`: `TODO`(할 일) / `IN_PROGRESS`(진행 중) / `DONE`(완료). 새 할 일은 `TODO`로 시작한다.
- `assigneeId`, `dueDate`는 없으면 `null`. 담당자 이름은 응답의 `members`에서 찾는다 (팀을 나간 담당자는 `members`에 없다).
- 팀원 누구나 만들고, 고치고, 상태를 바꾸고, 지운다. 팀마다 100개까지 (넘으면 `409 COLLAB_012`).
- 담당자는 이 팀의 팀원이어야 한다 (아니면 `400 COLLAB_011`). 만들 때와 고칠 때 모두 같다.
- 수정(`PUT`)은 제목·담당자·마감일을 통째로 바꾸고 상태는 그대로 둔다. 담당자·마감일을 비우려면 `null`.
- 다른 팀의 할 일 번호로 고치거나 지우면 `404 COLLAB_010`.
- `version`: 고칠 때마다 1씩 오르는 번호(낙관적 락). 수정(`PUT`)에는 화면이 받은 `version`을 그대로 보낸다.
  그 사이 다른 팀원이 고쳤으면 덮어쓰지 않고 `409 COLLAB_013` → 화면은 목록을 새로 불러온다.
  상태 바꾸기(`PATCH`)·삭제는 `version`을 받지 않지만, 같은 순간에 다른 요청과 겹치면 `409 COLLAB_013`.
  자세한 이유: `docs/troubleshooting/collab-concurrency.md`

```json
POST /api/workspaces/12/tasks
{ "title": "로그인 API", "assigneeId": 7, "dueDate": "2026-12-20" }

PATCH /api/workspaces/12/tasks/3
{ "status": "DONE" }

PUT /api/workspaces/12/tasks/3
{ "title": "로그인 API + 테스트", "assigneeId": 7, "dueDate": "2026-12-20", "version": 2 }
```

## 에러 코드

| 코드 | 상태 | 뜻 |
| --- | --- | --- |
| COLLAB_001 | 403 | 이 팀의 팀원이 아님 |
| COLLAB_002 | 403 | 모임 시간은 팀장만 정할 수 있음 |
| COLLAB_003 | 404 | 링크 없음 (다른 팀 링크 포함) |
| COLLAB_004 | 400 | slots 형식이 틀림 (길이 105, 0/1만) |
| COLLAB_005 | 400 | 모임 시간 범위가 틀림 |
| COLLAB_006 | 400 | 링크 주소가 http(s)://로 시작하지 않음 |
| COLLAB_007 | 409 | 링크는 팀마다 30개까지 |
| COLLAB_008 | 403 | 진행 단계는 팀장만 바꿀 수 있음 |
| COLLAB_009 | 400 | 진행 단계 개수(2~10)·이름(1~20자)·지금 단계 번호가 틀림 |
| COLLAB_010 | 404 | 할 일 없음 (다른 팀 할 일 포함) |
| COLLAB_011 | 400 | 담당자가 이 팀의 팀원이 아님 |
| COLLAB_012 | 409 | 할 일은 팀마다 100개까지 |
| COLLAB_013 | 409 | 할 일을 다른 팀원이 먼저 바꿈 (보낸 `version`이 옛것이거나 같은 순간에 겹침) |
| COLLAB_014 | 400 | 고를 수 없는 모임 날짜 (이미 지남, 다음 주보다 뒤, 프로젝트 기간 밖) |
| COLLAB_015 | 404 | 모임 없음 (다른 팀 모임 포함) |
| COLLAB_016 | 409 | 이미 정한 모임과 시간이 겹침 |
| COLLAB_017 | 409 | 남은 모임은 팀마다 10개까지 |
| COLLAB_018 | 404 | 링크 카테고리 없음 (다른 팀 것 포함) |
| COLLAB_019 | 409 | 이미 있는 링크 카테고리 이름 |
| COLLAB_020 | 409 | 링크 카테고리는 팀마다 10개까지 |
| COMMON_001 | 400 | 제목·주소가 비었거나 너무 김 (링크 제목 50자, 주소 500자, 링크 카테고리 이름 20자, 할 일 제목 50자), `stages`·`currentIndex`·`status`가 없거나 틀림, 날짜 형식이 틀림 |