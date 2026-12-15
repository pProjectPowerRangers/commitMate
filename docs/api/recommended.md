# 홈 추천 API "나에게 맞는 프로젝트" (C-11 최소안, 이슈 #42)

## 요청

`GET /api/projects/recommended` · 로그인 필수

주의: SecurityConfig가 `GET /api/projects/{projectId}`(상세)를 공개로 열어 두어서 이 주소도 그 패턴에 걸려 토큰 없이 들어온다.
그래서 컨트롤러(`RecommendationController`)가 직접 `userId == null`이면 401 AUTH_001을 준다.
주소 연결은 스프링이 글자 그대로인 `/recommended`를 `{projectId}`보다 먼저 골라서 상세 API와 겹치지 않는다 (`RecommendationControllerTest`).

## 응답 200

```json
{
  "hasSkills": true,
  "projects": [
    { "project": { "id": 1, "title": "팀 프로젝트 팀원 매칭 웹 서비스", "...": "목록 카드와 같은 모양" },
      "matchScore": 47, "contribution": 100, "reason": "팀에 부족한 필수 기술을 채워요: React" }
  ]
}
```

| 필드 | 설명 |
|---|---|
| hasSkills | 보유 기술이 없으면 false. 이때 기여도는 전부 0이라 매칭 점수 순서가 된다 → 화면에 프로필 안내 |
| projects | 최대 5개, 이 순서 그대로 보여 준다 |
| project | `GET /api/projects` 목록 카드(ProjectSummaryResponse)와 같은 모양 |
| contribution | 내가 합류하면 기여도 0~100. 팀이 이미 요구 기술을 다 채웠으면 null |
| reason | 추천 이유 중 가장 중요한 문장 하나, 없으면 null |

## 고르는 규칙

1. 후보: 목록 화면의 "모집 중만"과 같은 조건(모집 중 + 마감일 안 지남), 최근 등록 순으로 최대 50개
2. 내가 팀장이거나 이미 팀원인 프로젝트는 뺀다
3. 프로젝트마다 C-9 내 매칭 미리보기와 같은 계산 → 추천 카드 숫자 = 상세 화면 미리보기 숫자
4. 정렬: 기여도 높은 순(null은 맨 뒤) → 매칭 점수 높은 순 → 마감 빠른 순 → id
5. 상위 5개

## 측정과 한계 (최소안)

프로젝트마다 스냅샷(팀원·팀원 기술·기술 이름)을 따로 읽어서 쿼리 수가 후보 수에 비례한다.
`RecommendationServiceTest.measureQueries` (H2, 2026-12-14):

| 후보 | 쿼리 | 시간 |
|---|---|---|
| 1개 | 12 | 22ms |
| 10개 | 39 | 110ms |
| 30개 | 99 | 308ms |

시드(9개) 시연에는 충분하다. 후보가 많아지면: ① 후보들의 팀원 기술을 IN 쿼리 한 번으로 읽기(C-7과 같은 방법) ② 사용자별 결과를 몇 분 캐시.
