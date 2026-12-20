# 공고 지원 전 질문 API

12/19 사용자 테스트 반영. 지원하기 전에 팀 분위기·담당 업무를 팀장에게 물어볼 곳이 없다는 의견(인터뷰 4번, 설문 S04)이 있어서 만들었다.
누구나 읽고, 로그인한 사람은 질문을 남기고, 팀장만 답을 단다. 질문과 답은 모두에게 보인다.

## 1. 질문 목록 — `GET /api/projects/{projectId}/questions`

로그인 없이 볼 수 있다. 최근 질문이 위.

```json
[
  {
    "questionId": 5,
    "content": "회의는 대면인가요?",
    "askerName": "도윤",
    "createdAt": "2026-12-19T20:10:00+09:00",
    "answer": "주 1회 대면, 나머지는 디스코드예요",
    "answeredAt": "2026-12-19T21:00:00+09:00"
  }
]
```

| 필드 | 타입 | 설명 |
| --- | --- | --- |
| `askerName` | string \| null | 질문한 사람 이름. 없으면 null |
| `answer`, `answeredAt` | string \| null | 팀장이 아직 답하지 않았으면 null |

## 2. 질문 남기기 — `POST /api/projects/{projectId}/questions` (로그인)

요청 `{ "content": "회의는 대면인가요?" }` (1~300자, 앞뒤 공백은 지워서 저장) → 201 + 질문 한 개

## 3. 답 달기 — `PUT /api/projects/{projectId}/questions/{questionId}/answer` (팀장)

요청 `{ "answer": "주 1회 대면이에요" }` (1~300자) → 200 + 질문 한 개. 이미 답이 있으면 바꾼다.

## 에러

| 상황 | 상태 | 코드 |
| --- | --- | --- |
| 빈 칸·300자 초과 | 400 | COMMON_001 |
| 로그인 안 함 (질문·답) | 401 | — |
| 팀장이 아닌데 답하려 함 | 403 | PROJECT_019 |
| 없는 공고 | 404 | PROJECT_001 |
| 이 공고에 없는 질문 번호 | 404 | PROJECT_018 |
