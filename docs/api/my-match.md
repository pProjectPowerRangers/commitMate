# 내 매칭 미리보기 API (C-9, 이슈 #40)

로그인한 사용자가 프로젝트 상세에서 "지금 지원하면 몇 점이고, 팀에 얼마나 보탬이 되나"를 지원 전에 본다.
계산은 지원자 상세(C-4 `GET /api/projects/{projectId}/applicants/{applicationId}`)와 **같은 계산기·같은 스냅샷**이라,
지원한 뒤 팀장이 보는 숫자와 똑같다 (그 사이 팀 구성이 안 바뀌었다면). 테스트 `MyMatchServiceTest.sameAsLeaderView`.

## 요청

`GET /api/projects/{projectId}/my-match` · 로그인 필수 (`Authorization: Bearer ...`)

## 응답 200

```json
{
  "projectId": 12,
  "viewer": "CANDIDATE",
  "hasSkills": true,
  "matchScore": 47,
  "scores": { "skill": 55, "interest": 0, "availability": 72 },
  "contribution": 100,
  "teamFullyCovered": false,
  "coverage": { "before": 60, "after": 100 },
  "skills": [
    { "skillId": 3, "name": "React", "importance": "REQUIRED", "requiredLevel": 2,
      "applicantLevel": 3, "teamMaxLevel": 0, "effect": "FILLS" }
  ],
  "summary": { "requiredHave": [{ "name": "React", "fills": true }], "requiredMissing": ["Java", "Spring Boot"], "slotMatch": true },
  "reasons": ["..."]
}
```

| 필드 | 설명 |
|---|---|
| viewer | `CANDIDATE` 아직 팀원 아님(지원 전·검토 중·거절·취소 모두) · `MEMBER` 승인된 팀원 · `LEADER` 팀장 |
| hasSkills | 보유 기술 0개면 false → 화면 "프로필에 기술을 등록하면 정확해져요" |
| contribution | 0~100. `MEMBER`·`LEADER`이거나 팀이 이미 요구 기술을 다 채웠으면(`teamFullyCovered`) null |
| coverage | 지금 팀 → 내가 합류하면. `CANDIDATE`가 아니면 null |
| skills[].teamMaxLevel | 팀원 최고 레벨 숫자만 (누가 가졌는지는 안 보임). `MEMBER`·`LEADER`는 나를 뺀 팀 기준 |
| skills[].effect | 3색 막대 색. `CANDIDATE`일 때만, 아니면 null |

모양은 지원자 상세의 `scores`·`coverage`·`skills`·`summary`·`reasons`와 같아서 프론트는 `SkillCompareRow`를 그대로 쓴다.

## 에러

| 상황 | 상태 | code |
|---|---|---|
| 토큰 없음·만료 | 401 | AUTH_001 (SecurityConfig: 공개는 `GET /api/projects/{projectId}` 한 단계뿐) |
| 프로젝트 없음 | 404 | PROJECT_001 |
| 토큰의 회원이 DB에 없음 | 404 | APPLY_013 |

## 왜 팀원·팀장은 기여도가 없나

이미 팀에 있는 사람을 "합류하면"으로 계산하면 자기 자신과 비교하게 되어 기여도가 늘 0이 된다.
지원자 상세에서 승인된 지원서의 기여도를 null로 내리는 것과 같은 규칙이다.
