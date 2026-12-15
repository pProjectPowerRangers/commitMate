# 협업 공간 API

로그인 필요. 그 프로젝트 팀의 팀원(팀장 포함)만 쓸 수 있고, 아니면 `403 COLLAB_001`.
사용자는 토큰으로 정해진다. 날짜·시각은 서울 기준.

| 메서드 | 주소 | 설명 | 성공 |
| --- | --- | --- | --- |
| GET | `/api/workspaces` | 내 협업 공간 목록. 팀원이 2명 이상인 팀만, 최근 합류 먼저 | 200 |
| GET | `/api/workspaces/{projectId}` | 한눈에 보기: 팀원·링크·모임 시간·이번 주 출석·진행 단계 | 200 |
| POST | `/api/workspaces/{projectId}/links` | 링크 추가 `{title, url}` (팀원 누구나) | 201 |
| DELETE | `/api/workspaces/{projectId}/links/{linkId}` | 링크 삭제 (팀원 누구나) | 204 |
| POST | `/api/workspaces/{projectId}/attendance` | 오늘 체크인. 이미 했으면 그 기록을 그대로 | 200 |
| GET | `/api/workspaces/{projectId}/availability` | 팀원 전원의 가능 시간 (안 적었으면 `slots: null`) | 200 |
| PUT | `/api/workspaces/{projectId}/availability/me` | 내 가능 시간 저장 `{slots}` | 204 |
| PUT | `/api/workspaces/{projectId}/meeting` | 모임 시간 정하기 `{dayOfWeek, startHour, endHour}` (팀장만) | 200 |
| PUT | `/api/workspaces/{projectId}/progress` | 진행 단계 저장 `{stages, currentIndex}` (팀장만) | 200 |

## 가능 시간 slots

`'0'`/`'1'`로 된 105글자. 요일 7개(월=0) × 9~23시 15칸, 칸 번호 = `요일 × 15 + (시 − 9)`.
한 칸은 그 시각부터 1시간이다 (23시 칸 = 23:00~24:00). 매주 반복.

## 모임 시간

팀장이 "일정 맞추기"의 추천 모임 시간(2시간 연속으로 많이 겹치는 순, 화면에서 계산) 중 하나를 고른다.
다시 고르면 바뀐다. `dayOfWeek` 월=0 ~ 일=6, 시간은 `[startHour, endHour)`, 9~24시 안에서 1시간 이상.
응답의 `attendeeIds`는 지금 가능 시간 기준으로 그 시간이 모두 되는 팀원이다 (조회할 때 계산).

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
| COMMON_001 | 400 | 제목·주소가 비었거나 너무 김 (제목 50자, 주소 500자), `stages`·`currentIndex`가 없거나 `stages` 안에 null |