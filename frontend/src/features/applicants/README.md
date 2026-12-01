# 지원자 탭 (C-5)

브라우저에서 도는 프론트 코드. 계산(기여도·배지·막대 색·정렬)은 전부 서버(C-1 InsightCalculator)가 하고,
여기서는 받은 JSON을 화면에 그리기만 한다. 규칙을 바꾸려면 백엔드를 고친다.

서버(Spring) ──JSON──> api.ts ──> 화면 컴포넌트

| 파일 | 하는 일 | 백엔드로 치면 |
|---|---|---|
| types.ts | 받을 데이터의 모양 (docs/api/applicants.md와 1:1) | ApplicantInsight record |
| labels.ts | 코드 값 → 화면 글자·색 변환표 | Reason.Type 한글 문구 |
| mock/applicants.mock.ts | 서버 대신 쓰는 가짜 응답 | 테스트 Fixtures |
| api.ts | 서버에 요청하고 응답 받기 (지금은 목 데이터) | 컨트롤러를 부르는 쪽 |

C-4 연결 시: api.ts 함수 안만 서버 호출로 바꾸고, sortLikeServer와 mock 폴더는 지운다.