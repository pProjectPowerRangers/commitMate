# 마이페이지 API (D-5)

> 작성 D(우주) · 2026-12-08 · 관련 이슈 #26

## 1. 공통

- 셋 다 `GET`, 인증 필요 (JWT). 사용자는 **토큰 속 회원 번호**로 정해지고 `X-User-Id` 헤더는 읽지 않음
- 응답은 배열 하나 (페이지네이션 없음). 없으면 `[]`
- 시각은 ISO-8601 `+09:00` (C-4 지원자 목록과 같은 형식), 날짜는 `yyyy-MM-dd`
- 저장하지 않고 조회할 때마다 현재 상태를 계산. 다른 계정이 승인·거절하면 다음 조회부터 바뀐 상태가 나옴
  (화면은 지원 내역·소속 팀을 30초마다, 창으로 돌아올 때 다시 부름)
- 각 목록은 그 모듈의 Service로 가져온다 (`ProjectService.getMyProjects`, `ApplicationService.getMyApplications`, `TeamService.getMyTeams`)

## 2. 내가 만든 프로젝트 `GET /api/users/me/projects`

내가 팀장인 프로젝트 전부 (상태 무관), 최신 등록순.
항목 모양은 프로젝트 목록 카드(`GET /api/projects`의 `content[]`, `ProjectSummaryResponse`)와 같음.

## 3. 내 지원 내역 `GET /api/users/me/applications`

내가 낸 지원서 전부 (검토 중·승인·거절·취소), 최근 지원 먼저 (같은 시각이면 지원서 번호 역순).

| 필드 | 타입 | 설명 |
|---|---|---|
| `applicationId` | number | |
| `project.id` · `title` | number · string | |
| `project.status` | `RECRUITING` \| `CLOSED` \| `IN_PROGRESS` \| `COMPLETED` | 검토 중인데 모집이 끝난 경우를 화면이 알 수 있게 |
| `project.deadline` | string (date) | 모집 마감일 |
| `role` | `BACKEND` \| `FRONTEND` \| `DEVOPS` \| `AI_DATA` \| `UI_UX` \| `PLANNING` | 지원한 역할 |
| `status` | `PENDING` \| `APPROVED` \| `REJECTED` \| `CANCELED` | |
| `appliedAt` | string (+09:00) | 지원일. 재지원하면 새로 찍힘 |

지원 동기는 넣지 않음.

**지원 취소** (PR #81 리뷰 제안): 화면은 `PENDING` 줄에만 "지원 취소" 버튼을 보이고, 확인 창을 거쳐
C-2의 `DELETE /api/applications/{applicationId}`(204)를 부른다. 새 API는 없다.
- 취소해도 같은 프로젝트에 다시 지원할 수 있다 (`CANCELED` → `PENDING` 재지원). 다시 지원할 수 없는 건 거절된 지원서뿐
- 그사이 팀장이 먼저 처리했으면 409 `APPLY_008`(이미 처리됨) 또는 `APPLY_009`(동시 수정). 공통 에러 토스트로 서버 문구를 보여 주고 목록을 다시 불러온다
- 이 API가 토큰 속 회원 번호를 쓰는 건 #83부터다. #83 전 main에서는 `X-User-Id` 헤더를 읽어서, 로그인만 한 상태로는 400이 난다

## 4. 소속 팀 `GET /api/users/me/teams`

내가 팀원인 팀 전부 (**내가 팀장인 팀 포함**), 최근 합류 먼저.

| 필드 | 타입 | 설명 |
|---|---|---|
| `teamId` | number | |
| `project.id` · `title` · `status` | | |
| `project.startDate` · `endDate` | string (date) | 프로젝트 기간 |
| `myRole` | 역할 enum | 이 팀에서 내 역할 |
| `leader` | boolean | 내가 팀장이면 true |
| `joinedAt` | string (+09:00) | 합류 시각 (팀장은 프로젝트 등록 시각) |
| `memberCount` | number | 팀장 포함 현재 팀원 수 |

## 5. 에러

| 상태 | code | 언제 |
|---|---|---|
| 401 | `AUTH_001` | 토큰 없음·만료·가짜 |
