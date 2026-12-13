# 인앱 알림 API (D-9, #45)

로그인 필요. 사용자는 토큰으로 정해진다(`X-User-Id`는 읽지 않음). 실패는 `{ "code", "message" }`.

| 메서드 | 경로 | 응답 |
|---|---|---|
| GET | `/api/notifications` | 내 알림 최근 50개, 최근 것 먼저(읽은 것 포함) |
| GET | `/api/notifications/unread-count` | `{ "count": 3 }` 상단 종 배지. 화면이 30초마다 부름 |
| PATCH | `/api/notifications/{id}/read` | 204. 이미 읽었어도 204. 없음 404 `NOTIFICATION_001`, 남의 알림 403 `NOTIFICATION_002` |
| PATCH | `/api/notifications/read-all` | 204. 요청 본문 없이 내 미읽음 알림 전체를 읽음 처리한다. 최근 50개 이전 알림도 포함하며 이미 모두 읽었어도 성공한다. |

```json
[
  {
    "notificationId": 31,
    "type": "APPLICATION_APPROVED",
    "message": "**CommitMate** 지원이 승인됐어요. 팀에 합류했어요!",
    "projectId": 12,
    "read": false,
    "createdAt": "2026-12-11T14:10:00+09:00"
  }
]
```

- `type`: `NEW_APPLICATION`(팀장에게), `APPLICATION_APPROVED`·`APPLICATION_REJECTED`(지원자에게)
- `message`: 만들 때 완성해서 저장한 문장(255자 초과 시 잘라서 `…`). 화면은 `**굵게**`만 굵은 글씨로, 줄바꿈(`\n`)은 줄을 바꿔 보여 준다
- `projectId`: 알림을 누르면 이동할 프로젝트. 새 지원은 `/projects/{id}/manage?tab=applicants`, 승인·거절은 `/projects/{id}`

## 화면 갱신

- 로그인 중에는 읽지 않은 수를 30초마다 갱신한다. 알림 목록은 팝오버를 열 때 조회하고 열려 있는 동안 30초마다 갱신한다.
- 전체 읽음을 누르면 팝오버를 유지하고 목록과 읽지 않은 수를 다시 조회한다.
- 새 지원 알림을 누르면 같은 프로젝트의 지원자 탭을 이미 보고 있어도 지원자 데이터를 다시 조회한다.

## 이벤트 연결 (C-8, #39 합의 후)

알림은 지원·승인·거절 이벤트를 `@TransactionalEventListener(AFTER_COMMIT)` + `@Async`로 받아 만든다.
커밋된 뒤에만 실행되어 롤백된 승인에는 알림이 생기지 않고, 알림이 실패해도 승인은 그대로다.

이벤트 이름·필드와 알림 문구는 아직 합의 전이라 `NotificationEventListener`에 **주석 초안**으로만 있다.
확인할 것은 그 파일의 `[추천 1]`~`[추천 8]` 줄 참고(PR에서 줄마다 의견을 달 수 있게 한 줄에 하나씩 적음): 이벤트 이름, 필드(받는 사람·프로젝트 제목·역할 이름·일괄 거절 여부),
일괄 거절(정원 충족·프로젝트 마감)도 알릴지, 재지원도 "새 지원"으로 알릴지, 문구.
