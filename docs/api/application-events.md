# 지원·승인·거절 이벤트 (C-8, 이슈 #39)

알림(D-9, PR #104)이 승인 로직을 몰라도 동작하도록, 지원 모듈이 트랜잭션 안에서 이벤트를 발행한다.
알림 리스너는 `@TransactionalEventListener(AFTER_COMMIT)`로 **커밋된 것만** 받는다.

## 이벤트 (패키지 `com.commitmate.backend.application.event`)

| 이벤트 | 필드 | 받는 사람 | 발행 위치 |
|---|---|---|---|
| `ApplicationSubmittedEvent` | applicationId, leaderId, projectId, projectTitle, roleLabel | 팀장 | `ApplicationService.apply()` saveAndFlush 성공 뒤 (새 지원·재지원 모두) |
| `ApplicationApprovedEvent` | applicationId, applicantId, projectId, projectTitle | 지원자 | `ApplicationService.approveOnce()` 끝 (승인 트랜잭션 안) |
| `ApplicationRejectedEvent` (bulkRejected=false) | applicationId, applicantId, projectId, projectTitle, bulkRejected | 지원자 | `ApplicationService.reject()` |
| `ApplicationRejectedEvent` (bulkRejected=true) | 위와 같음 | 각 지원자 | `ApplicationService.rejectRemainingPending()` (마지막 자리 승인), `ProjectApplicationsAdapter.rejectPending()` (수정으로 정원 충족·직접 마감·자정 자동 마감) |

- `roleLabel`은 한국어 이름("백엔드", "프론트엔드", "DevOps", "AI·데이터", "UI/UX", "기획"). `RoleLabel.of()`와 같은 표.
- 필드는 id·문자열 값만 담는다. 리스너가 `@Async`로 커밋 뒤 다른 스레드에서 돌기 때문에 엔티티를 넘기면 LAZY 필드에서 `LazyInitializationException`이 난다.
- `projectTitle`은 발행 시점 제목. 나중에 제목이 바뀌어도 이미 보낸 알림은 옛 제목이다.

## 꼭 지킬 것

1. **트랜잭션 안에서 발행.** 트랜잭션 밖에서 발행하면 AFTER_COMMIT 리스너가 에러 없이 이벤트를 버린다.
2. **승인은 `approveOnce()` 안에서만.** C-6 때문에 `approve()`는 `@Transactional(SUPPORTS)`라 본문에 트랜잭션이 없다.
   `approveOnce()`는 시도마다 새 트랜잭션이라, 낙관적 락 재시도 때 롤백된 시도의 이벤트는 버려지고 커밋된 시도의 것 하나만 나간다 (중복 알림 없음).
3. Spring Data `@DomainEvents`는 쓰지 않는다. 우리 코드는 `save()` 없이 변경 감지로 UPDATE하는데, 도메인 이벤트는 `save()`를 불러야만 나간다.

## 알림이 없는 경우 (합의, #104)

- **지원 취소**: 알림 없음.
- **프로젝트 삭제** (`ProjectManageService.delete()`): 검토 중 지원서가 거절을 거치지 않고 바로 지워져서 지원자에게 알림이 가지 않는다.
  알림을 보내도 링크가 삭제된 프로젝트(404)를 가리킨다 → 이번에는 보내지 않고 **알려진 한계**로 둔다.
  나중에 한다면: 삭제 전에 `ApplicationRejectedEvent`와 별도의 "프로젝트 삭제" 이벤트(링크 없음)를 발행.

## 테스트

- `ApplicationEventPublishTest`: 경우마다 어떤 이벤트가 몇 개, 어떤 값으로 나가나 (`@RecordApplicationEvents`)
- `ApplicationEventCommitTest`: 커밋된 것만 AFTER_COMMIT 리스너에 도착, 롤백·예외면 0개 (완료 기준 "롤백된 승인에는 이벤트가 처리되지 않음")
