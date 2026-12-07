# CommitMate 계산 규칙 v1.0 (S0-4 확정본)

> 담당 C(seoyeon) · 확정 2026-11-26 · 근거: 현서 기획서 "3. 계산 규칙"
> 점수는 팀장의 판단을 돕는 **보조 지표**이며 실력 평가가 아니다. 협업 온도는 매칭 점수에 넣지 않는다.

## 0. 기호
| 기호 | 뜻 |
|---|---|
| L(u,s) | 사용자 u의 기술 s 레벨 (1~4, 미보유 = 0) |
| r(s) | 프로젝트 요구 레벨 (1~4, 기본 2) |
| w(s) | 중요도: 필수 3, 우대 1 (초기값) |
| T | **승인된** 팀원 집합 (팀장 포함, 검토 중 지원자 제외) |

## 1. 공식
| 항목 | 공식 |
|---|---|
| skillMatch | 100 × Σ w·min(1, L/r) / Σ w |
| interestMatch | 100 × (프로젝트 분야 중 관심 분야와 겹친 개수) / (프로젝트 분야 개수). 분야 1~3개 |
| availabilityMatch | 70 × min(1, 사용자 주당 시간 / 기대 시간) + 30 × (시간대 하나라도 겹침 ? 1 : 0) |
| matchScore | 0.6·skillMatch + 0.2·interestMatch + 0.2·availabilityMatch |
| Coverage(T) | 100 × Σ w·min(1, max_{m∈T} L(m,s) / r) / Σ w (팀 최고 레벨, 합산 아님) |
| contribution(a) | 100 × (Coverage(T∪{a}) − Coverage(T)) / (100 − Coverage(T)) |

## 2. 확정한 결정
| # | 항목 | 결정 |
|---|---|---|
| 1 | 반올림 | 계산은 정확한 분수로 끝까지 유지, **화면 표시 직전에만 정수 HALF_UP**. 단, 정확한 값이 100 미만이면 표시는 **최대 99** (99.72 → 99, "100"은 진짜 다 채웠을 때만. PR #50 코멘트 5). 정렬은 반올림 전 값. (double 금지: 12.5가 12.4999…가 될 수 있음. L/r 분모를 12로 통일하면 분자·분모가 모두 정수) |
| 2 | 레벨 | 미보유 0, 부분 충족은 선형 L/r, 요구 레벨 초과분은 점수 미반영(추천 이유 문구로만 표시), 요구하지 않은 기술은 계산 제외 |
| 3 | 커버리지·기여도 | 팀 커버리지 100이면 기여도 **값 없음**, 카드에 "요구 기술을 모두 충족한 팀", 정렬은 매칭 점수순. 기여도는 항상 0~100. 정원 초과 역할 지원자도 계산하고 배지만 추가 |
| 4 | 가능 시간 | 사용자 시간이 기대 시간보다 많아도 상한 70. 시간대는 겹침 여부만. 비어 있으면 해당 파트 0점 + 추천 이유 "가능 시간 미입력" |
| 5 | 비율·가중치 | 60/20/20, 필수 3·우대 1, 시간 70/30. **초기값**: `application.yml`의 `commitmate.scoring`으로 분리 완료(C-1, `ScoringWeights`), Sprint 2 시드 데이터로 조정. 합이 100이 아니거나 필수 < 우대면 서버 시작 실패 |
| 6 | 정렬 동점 | 기여도 desc → 매칭 점수 desc → 지원일 asc |
| 7 | 관심 분야 (12/2 팀 결정) | 프로젝트 분야는 **1~3개 다중 선택**, 값 WEB/MOBILE/AI/DATA/GAME/INFRA/IOT(기타 없음). 점수 = 겹친 개수 ÷ **프로젝트 분야 개수** × 100 → 지원자가 관심 분야를 많이 골라도 손해 없음. 나누어떨어지지 않으면 결정 1대로 정확값 유지·표시만 반올림(1/3 → 33, 2/3 → 67). 관심 분야 미입력이면 0점. **프로젝트 분야 0개**는 등록 API(B-1)가 1~3개로 막고, 계산기도 0으로 나누지 않게 `IllegalArgumentException`(요구 기술 0개와 같은 방식). 하나라도 겹치면 추천 이유 `INTEREST_MATCH` |

## 3. 예시 계산표 (단위 테스트와 동일)
요구 기술: Java(필수 r2), Spring Boot(필수 r2), React(필수 r2), Docker(우대 r2), 중요도 합 10.
현재 팀: 팀장(Java 3, Spring Boot 3) → 커버리지 **60**

| 지원자 | 보유 기술 | skillMatch | 합류 후 커버리지 | 기여도 (정확값 → 표시) |
|---|---|---|---|---|
| A | Java 4, Spring Boot 4, Docker 1 | 65 | 65 | 12.5 → **13** |
| B | React 3, Java 1, Docker 2 | 55 ("필수 Spring Boot 미보유 (팀이 충족 중)") | 100 | 100 |
| (없음) | — | 0 | 60 | 0 |
| React 1만 | React 1 | 15 | 75 | 37.5 → 38 |

매칭 점수 예시 (기대 10h·주말):
- A: 분야 일치, 10h·주말 → 0.6×65 + 20 + 20 = **79**
- B: 분야 불일치, 6h·주말(availability 72) → 33 + 0 + 14.4 = 47.4 → **47**

## 4. 경계 케이스
| 상황 | 결과 |
|---|---|
| 팀 커버리지 이미 100 | 기여도 없음, 매칭 점수순 정렬 |
| 팀장이 요구 기술을 하나도 없음 (커버리지 0) | 기여도 = 합류 후 커버리지 |
| 레벨 1 세 명 vs 레벨 3 한 명 (r=3) | 최댓값 기준이라 각각 1/3, 1 (합산 안 함) |
| 승인으로 팀 커버리지 100 도달 | 남은 지원자 기여도가 모두 "없음"으로 바뀜 |
| 사용자 주당 시간 0 / 미입력 | 시간 파트 0점 |
| 요구 r=3, 레벨 1 / 2 | 33.33 → 33 / 66.67 → 67 |
| 정확한 값 99.5 이상 100 미만 (예: 99.72) | 표시 99 (100 아님) |
| 레벨 0·5·null, 요구 레벨 0·5 | IllegalArgumentException |
| 요구 기술 0개 | IllegalArgumentException (등록 시 필수(`mandatory = true`) 기술 1개 이상 강제, 우대 기술만으로는 등록 불가) |
| 요구 기술 skillId 중복 | IllegalArgumentException (중복이면 가중치가 두 번 반영됨. 예: Java 필수 ×2 + React 필수에서 React만 가진 사람 50 → 33) |
| 프로젝트 기대 시간 0·null, 시간대 없음 | IllegalArgumentException |

## 5. 다른 담당에게 요청할 것
- **A(현서)**: 프로필에서 주당 가능 시간·선호 시간대 필수 입력, 기술 레벨은 1~4만 허용
- **B(hwangddijoon)**: 프로젝트 등록 시 필수 기술 1개 이상, 요구 레벨 1~4, 기대 시간 1~40, 시간대 1개 이상 검증
- **팀 전체**: 예시표의 A 기여도 13은 "12.5를 HALF_UP"한 값임을 기획서에 각주로 추가

## 6. 테스트
`backend/src/test/java/com/commitmate/backend/matching/ScoringRulesTest.java` (JUnit 5 `@ParameterizedTest`, AssertJ). 358개 케이스 통과(기여도 0~100 불변식 무작위 300개 포함, seed 고정).
`MatchingEngineTest.java` (C-1): 표시 최대 99, 가중치 바꿔 끼우기, yml 바인딩·잘못된 값 시작 실패, `MatchingService` 예시표. 23개. 둘 다 DB 없이 `./gradlew test --tests 'com.commitmate.backend.matching.*'`로 실행.

## 7. Spring에서 쓰는 법 (C-1)
- 주입: `MatchingService` (계산기는 순수 자바, `MatchingConfig`가 yml 가중치로 빈 등록)
- 입력: `ProjectCriteria(요구 기술, 기대 시간·시간대, 분야 1~3개)`, `Candidate(기술 맵, 가능 시간·시간대, 관심 분야)`. 엔티티 → record 변환은 C-4에서
- 출력: `MatchBreakdown(skill, interest, availability, total)`, `coverage`, `contribution`(팀 100이면 empty), `rank`(기본 정렬)
- 회의 뒤로 미룬 것: 분야를 `ProjectField` enum으로 전환(지금은 문자열 Set, B-1 머지 후, 이슈 #3), 추천 이유·"필수 기술 미보유" 배지

## 8. 카드 태그·배지·기술별 효과·추천 이유 (C-1)

`InsightCalculator` (서비스에서는 `MatchingService.insight(...)`). 점수는 바꾸지 않고, 화면에 "왜 이 점수인지"를 보여주는 용도. 필드는 [지원자 API 명세](../api/applicants.md)와 1:1.

**기술별 효과 (상세 3색 막대)**: 팀이 이미 요구 레벨 이상 → `ALREADY_COVERED`, 아니고 지원자가 팀보다 높음 → `FILLS`, 그 외 → `NO_GAIN`. 정렬은 필수 먼저 → 팀이 부족한 것 먼저 → 이름. 지원서가 `PENDING`이 아니면 API(C-4)에서 `effect`를 null로 내보낸다.

**목록 카드 태그 (`summary`)**: 필수 기술만. 지원자 레벨 ≥ 요구 → `requiredHave`(effect가 FILLS면 `fills`=true, 화면 볼드), 미만 → `requiredMissing`. `slotMatch` = 시간대가 하나라도 겹침(주당 시간은 안 봄).

**배지**
| 배지 | 조건 |
|---|---|
| `COVERED_BY_TEAM` | 지원자가 요구 레벨 미만인 필수 기술이 있고, 그 기술들을 팀이 전부 채움 (하나라도 팀도 부족하면 안 붙음) |
| `ROLE_FULL` | 지원한 역할 정원이 이미 참 |

`MISSING_REQUIRED`는 11/28 결정으로 삭제 (`requiredMissing` 태그와 중복).

**추가 보유 기술 (`extraSkills`)**: 요구 기술이 아닌 지원자 기술. 레벨 높은 순 → 이름. 점수 미반영.

**추천 이유 (`reasons`, 상세 전용)**: FILLS인 기술만 이유가 되고, 같은 종류는 한 문장으로 묶음. 순서는 아래 표 순서.
| type | 문장 예 | 조건 |
|---|---|---|
| `REQUIRED_FILLED` | 팀에 부족한 필수 기술을 채워요: React | 필수, 요구 레벨 이상 |
| `REQUIRED_RAISED` | 필수 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요): Java | 필수, 요구 레벨 미만 |
| `PREFERRED_FILLED` | 팀에 부족한 우대 기술을 채워요: Docker | 우대, 요구 레벨 이상 |
| `PREFERRED_RAISED` | 우대 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요): Docker | 우대, 요구 레벨 미만 |
| `TIME_FIT` | 가능 시간과 시간대가 프로젝트와 맞아요 | h ≥ H 이고 시간대 하나 이상 겹침 |
| `INTEREST_MATCH` | 관심 분야가 프로젝트와 겹쳐요 | 프로젝트 분야 중 하나 이상이 관심 분야에 있음 |

예시표: B → 태그 보유 **React** · 시간대 일치 · 미보유 Java, Spring Boot / 배지 `COVERED_BY_TEAM` / 이유 React(필수), Docker(우대). A → 태그 보유 Java, Spring Boot · 시간대 일치 · 미보유 React / 배지 없음 / 이유 Docker 보강, 시간, 관심 분야.
