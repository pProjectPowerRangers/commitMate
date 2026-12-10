# 지원자 탭 (C-5)

브라우저에서 도는 프론트 코드. 계산(기여도·배지·막대 색·정렬)은 전부 서버(C-1 InsightCalculator)가 하고,
여기서는 받은 JSON을 화면에 그리기만 한다. 규칙을 바꾸려면 백엔드를 고친다.

서버(Spring) ──JSON──> api.ts ──> queries.ts(TanStack Query) ──> components/

| 파일 | 하는 일 | 백엔드로 치면 |
|---|---|---|
| types.ts | 받을 데이터의 모양 (docs/api/applicants.md와 1:1) | ApplicantInsight record |
| labels.ts | 코드 값 → 화면 글자·색 변환표 | Reason.Type 한글 문구 |
| mock/applicants.mock.ts | 서버 대신 쓰는 가짜 응답 + 정렬·필터·승인 흉내 | 테스트 Fixtures |
| api.ts | 서버에 요청하고 응답 받기 (USE_MOCK이면 목 데이터) | 컨트롤러를 부르는 쪽 |
| queries.ts | 캐시 키, 목록·상세 조회 훅, 승인·거절 훅(끝나면 목록·밸런스 새로고침) | 서비스 |
| components/ApplicantsTab.tsx | 탭 전체: 상태 필터·정렬 3종·카드 목록·안내 문구 | |
| components/ApplicantCard.tsx | 카드 한 장: 매칭·기여도·기술 요약·배지·승인/거절 | |
| components/ApplicantDetailDrawer.tsx | 카드 클릭 시 오른쪽 상세 (동기·점수 내역·커버리지 전후·3색 막대·추천 이유) | |
| components/SkillCompareRow.tsx | 3색 막대 한 줄 | |
| components/DecisionButtons.tsx | 승인·거절 버튼 + 확인 창 | |

C-4(#71) 연결됨: api.ts USE_MOCK=false. 서버 없이 화면만 볼 땐 true로 바꾼다 (mock 폴더는 그때 쓰려고 남겨 둠).
역할 이름은 서버 role.code를 constants/labels.ts ROLE_LABELS로 바꿔 보여 준다 (B-3과 같은 표).

지원하기 모달은 `features/applications/ApplyModal.tsx` (실제 지원 API 사용).
