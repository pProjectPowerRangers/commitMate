/**
 * 매칭·커버리지·기여도 계산 엔진 (C-1). DB·스프링 없이 순수 자바로 계산하고, 결과만 돌려준다.
 * 규칙 근거: docs/matching/scoring-rules.md
 *
 * <pre>
 * MatchingService (@Service, C-4 API가 부르는 입구)
 *  ├ MatchingCalculator   매칭 점수 = 기술 60% + 관심 20% + 시간 20%
 *  ├ CoverageCalculator   팀 커버리지, 기여도(합류하면 빈 곳을 얼마나 채우나)
 *  ├ InsightCalculator    카드 태그·배지·기술별 3색 효과·추천 이유
 *  └ ApplicantOrder       지원자 정렬 (기여도 → 매칭 → 지원일)
 *
 * 값 상자: Score(정확한 분수), SkillRequirement, Availability, ApplicantInsight
 * 설정: ScoringWeights (application.yml commitmate.scoring)
 * </pre>
 */
package com.commitmate.backend.matching;