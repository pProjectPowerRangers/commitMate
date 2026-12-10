package com.commitmate.backend.matching;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 계산 엔진의 Spring 입구. 컨트롤러·다른 서비스는 계산기를 직접 만들지 말고 이 서비스를 주입받아 쓴다.
 *
 * <ul>
 *   <li>계산 자체는 {@link MatchingCalculator}, {@link CoverageCalculator} (순수 자바)가 한다. 여기는 묶어서 넘겨주기만</li>
 *   <li>입력은 엔티티가 아니라 아래 record들이다. 엔티티 → record 변환은 C-4(지원자 목록 API)에서 붙인다
 *       → B의 프로젝트 엔티티가 바뀌어도 계산 엔진은 안 바뀐다</li>
 *   <li>DB 접근 없음, 상태 없음 → 트랜잭션 불필요</li>
 * </ul>
 */
@Service
public class MatchingService {

    /**
     * 공고 쪽 입력.
     *
     * @param requirements 요구 기술 (1개 이상)
     * @param availability 1인당 기대 시간 H + 시간대 (1개 이상)
     * @param fields       프로젝트 분야 1~3개 (WEB/MOBILE/AI/DATA/GAME/INFRA/IOT).
     *                     TODO(ProjectField): B-1에서 enum이 생기면 Set&lt;ProjectField&gt;로 바꾼다 (이슈 #3)
     */
    public record ProjectCriteria(List<SkillRequirement> requirements, Availability availability, Set<String> fields) { // String field → Set<String> fields로 바꿈. (프로젝트 분야를 1~3개 고르니까)
        public ProjectCriteria {    // record의 간결한 생성자
            // 분야가 null이면 Set.copyOf가 NPE를 던져 원인을 알기 어렵다 → 만들 때 바로 IAE로 막는다 (#67 리뷰)
            // 빈 Set도 여기서 막는다: 관심 분야 점수의 분모가 "프로젝트 분야 수"라서 0이면 계산이 안 된다
            if (fields == null || fields.isEmpty()) {
                throw new IllegalArgumentException("project fields required (1~3)");
            }
            requirements = List.copyOf(requirements);
            fields = Set.copyOf(fields);    // 받은 Set을 바꿀 수 없는 복사본으로 만듦
            Objects.requireNonNull(availability, "availability");
        }
    }

    /**
     * 지원자(사용자) 쪽 입력.
     *
     * @param skills       기술 id → 레벨 1~4 (미보유 기술은 넣지 않음)
     * @param availability 주당 가능 시간 h + 시간대. 미입력이면 weeklyHours null
     * @param interests    관심 분야. TODO(ProjectField): enum 전환
     */
    public record Candidate(Map<Long, Integer> skills, Availability availability, Set<String> interests) {
        public Candidate {
            skills = Map.copyOf(skills);
            availability = availability == null ? new Availability(null, Set.of()) : availability;
            interests = interests == null ? Set.of() : Set.copyOf(interests);
        }
    }

    /** 매칭 점수와 세 부분 점수. 카드에는 total.display(), 상세 화면에는 세 부분을 보여줄 수 있다. */
    public record MatchBreakdown(Score skill, Score interest, Score availability, Score total) {}

    private final MatchingCalculator matching;
    private final CoverageCalculator coverage;
    /** 가중치를 안 쓰는 계산기라 빈으로 따로 등록하지 않고 여기서 만든다.(private, final) */
    private final InsightCalculator insight = new InsightCalculator();

    public MatchingService(MatchingCalculator matching, CoverageCalculator coverage) {
        this.matching = matching;
        this.coverage = coverage;
    }

    /** matchScore = 0.6 skill + 0.2 interest + 0.2 availability (비율은 yml) */
    public MatchBreakdown match(ProjectCriteria project, Candidate user) {
        Score skill = matching.skillMatch(project.requirements(), user.skills());
        Score interest = matching.interestMatch(project.fields(), user.interests());    // 공고의 분야 Set과 지원자 관심 분야 Set을 1번 파일의 interestMatch()로 넘겨서 관심 분야 점수를 받는다.
        Score availability = matching.availabilityMatch(project.availability(), user.availability());
        return new MatchBreakdown(skill, interest, availability, matching.matchScore(skill, interest, availability));
    }

    /** 팀 커버리지. members = 승인된 팀원(팀장 포함)의 기술 맵 */
    public Score coverage(List<SkillRequirement> requirements, List<Map<Long, Integer>> members) {
        return coverage.coverage(requirements, members);
    }

    /** 기여도. 팀 커버리지가 이미 100이면 empty → 화면 "요구 기술을 모두 충족한 팀" */
    public Optional<Score> contribution(List<SkillRequirement> requirements, List<Map<Long, Integer>> members,
                                        Map<Long, Integer> applicantSkills) {
        return coverage.contribution(requirements, members, applicantSkills);
    }

    /**
     * 배지·추천 이유·기술별 3색 효과 (지원자 카드·상세 화면).
     *
     * @param members    승인된 팀원(팀장 포함)의 기술 맵
     * @param skillNames 기술 id → 화면 이름
     * @param roleFull   지원한 역할 정원이 이미 다 찼는지 → ROLE_FULL 배지
     */
    public ApplicantInsight insight(ProjectCriteria project, List<Map<Long, Integer>> members, Candidate user,
                                    Map<Long, String> skillNames, boolean roleFull) {
        return insight.analyze(project.requirements(), members, user.skills(), skillNames,
                project.availability(), user.availability(), project.fields(), user.interests(), roleFull); // 추천 이유 만드는 계산기(InsightCalculator)에도 분야 Set을 넘김.
    }

    /** 기본 정렬(기여도 → 매칭 점수 → 지원일)로 정렬한 새 목록. 원본은 바꾸지 않는다. */
    public List<ApplicantOrder.Ranked> rank(Collection<ApplicantOrder.Ranked> applicants) {
        return applicants.stream().sorted(ApplicantOrder.DEFAULT).toList();
    }
}
