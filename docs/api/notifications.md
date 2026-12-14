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

## 언제 알림이 생기나 (C-8 이벤트, #104 합의)

`NotificationEventListener`가 C-8 이벤트([application-events.md](application-events.md))를
`@TransactionalEventListener(AFTER_COMMIT)` + `@Async`로 받아 만든다.
커밋된 뒤에만 실행되어 롤백된 지원·승인·거절에는 알림이 생기지 않고, 알림이 실패해도 승인은 그대로다.

| 이벤트 | 받는 사람 | `type` | 문구 |
|---|---|---|---|
| `ApplicationSubmittedEvent` (새 지원·재지원) | 팀장 | `NEW_APPLICATION` | `**CommitMate**에 **백엔드** 역할 지원자가 있어요.` |
| `ApplicationApprovedEvent` | 지원자 | `APPLICATION_APPROVED` | `**CommitMate** 지원이 승인됐어요. 팀에 합류했어요!` |
| `ApplicationRejectedEvent` (`bulkRejected=false`) | 지원자 | `APPLICATION_REJECTED` | `**CommitMate** 지원이 아쉽게도 선정되지 않았어요.` |
| `ApplicationRejectedEvent` (`bulkRejected=true`, 정원 충족·프로젝트 마감) | 지원자 | `APPLICATION_REJECTED` | 위 문구 + 줄바꿈 + `모집이 마감됐어요.` |

- 지원 취소, 프로젝트 삭제 때 지워지는 검토 중 지원서는 알림이 없다 (합의, 알려진 한계).
- 확인: `NotificationEventListenerTest` (커밋 → 저장, 롤백·트랜잭션 밖 발행 → 없음)
