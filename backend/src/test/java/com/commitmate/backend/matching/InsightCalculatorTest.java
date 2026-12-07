package com.commitmate.backend.matching;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.*;

import static com.commitmate.backend.matching.Fixtures.*;
import static org.assertj.core.api.Assertions.*;

/**
 * InsightCalculator 테스트: 계산 결과(기술별 효과·카드 태그·배지·추천 이유)가 기대값과 같은지 확인한다.
 * 실제 서버 코드엔 포함되지 않고, ./gradlew test 할 때만 컴파일·실행된다 (JUnit 5 + AssertJ).
 * <p>
 * 기준: C-1 완료 기준 "추천 이유·배지 생성" + 지원자 API 명세(docs/api/applicants.md) 4장 예시.
 * 예시 데이터(Fixtures): 팀장(Java 3, Spring Boot 3), 요구 Java·Spring Boot·React 필수 r2, Docker 우대 r2.
 */
@DisplayName("C-1 카드 태그·배지·기술별 효과·추천 이유")
class InsightCalculatorTest {

    static final Map<Long, String> NAMES = Map.of(1L, "Java", 2L, "Spring Boot", 3L, "React", 4L, "Docker",
            5L, "AWS", 6L, "Figma");        // Long타입으로 기술 번호 씀
    static final Availability PROJECT_TIME = new Availability(10, slots("WEEKDAY_EVENING|WEEKEND"));

    final InsightCalculator calc = new InsightCalculator();

    ApplicantInsight analyze(Map<Long, Integer> applicant, Availability user, Set<String> interests, boolean roleFull) {
        return calc.analyze(EXAMPLE_REQS, List.of(LEADER), applicant, NAMES, PROJECT_TIME, user, Set.of("WEB"), interests, roleFull);
    }

    @Nested @DisplayName("기술별 효과 (상세 3색 막대)")       // @Nested는 테스트를 주제별 폴더처럼 묶어줌
    class Effects {
        @ParameterizedTest(name = "요구 {0}, 팀 {1}, 지원자 {2} → {3}")
        @CsvSource({    // 같은 테스트를 값만 바꿔 여러 번 돌리는 방법
                "2, 3, 4, ALREADY_COVERED", // 명세 예시
                "2, 0, 2, FILLS",
                "2, 1, 1, NO_GAIN",
                "2, 0, 1, FILLS",           // 요구엔 못 미쳐도 팀 레벨이 올라가면 FILLS
                "2, 2, 0, ALREADY_COVERED",
                "3, 1, 0, NO_GAIN"
        })
        void rule(int r, int team, int mine, SkillEffect expected) {
            assertThat(SkillEffect.of(r, team, mine)).isEqualTo(expected);  // 실제랑 기대 둘이 같아야 통과.
        }

        @Test @DisplayName("지원자 B: 필수 먼저 → 팀이 부족한 것 먼저 → 이름")
        void applicantB() {
            var skills = analyze(APPLICANT_B, null, Set.of(), false).skills();
            assertThat(skills).extracting(ApplicantInsight.SkillComparison::name, ApplicantInsight.SkillComparison::effect)
                    .containsExactly(
                            tuple("React", SkillEffect.FILLS),
                            tuple("Java", SkillEffect.ALREADY_COVERED),
                            tuple("Spring Boot", SkillEffect.ALREADY_COVERED),
                            tuple("Docker", SkillEffect.FILLS));
        }

        @Test @DisplayName("지원자 A의 React: 지원자 0, 팀 0 → NO_GAIN")
        void levels() {     // A의 첫 번째 기술(React)을 꺼내서, 지원자 0 · 팀 0이라 NO_GAIN인지 확인
            var react = analyze(APPLICANT_A, null, Set.of(), false).skills().get(0);
            assertThat(react.name()).isEqualTo("React");
            assertThat(react.applicantLevel()).isZero();
            assertThat(react.teamMaxLevel()).isZero();
            assertThat(react.effect()).isEqualTo(SkillEffect.NO_GAIN);
        }
    }

    @Nested @DisplayName("목록 카드 태그 (summary) — 명세 4장 예시")
    class Summary {
        @Test @DisplayName("B: 보유 React(볼드) · 시간대 일치 · 미보유 Java, Spring Boot")
        void applicantB() {
            var s = analyze(APPLICANT_B, new Availability(6, slots("WEEKEND")), Set.of(), false).summary();
            assertThat(s.requiredHave()).containsExactly(new ApplicantInsight.Have("React", true));
            assertThat(s.requiredMissing()).containsExactly("Java", "Spring Boot");
            assertThat(s.slotMatch()).isTrue(); // 6h < 10h여도 시간대만 겹치면 true
        }

        @Test @DisplayName("A: 보유 Java, Spring Boot(볼드 아님) · 시간대 일치 · 미보유 React")
        void applicantA() {
            var s = analyze(APPLICANT_A, new Availability(10, slots("WEEKEND")), Set.of(), false).summary();
            assertThat(s.requiredHave()).containsExactly(
                    new ApplicantInsight.Have("Java", false), new ApplicantInsight.Have("Spring Boot", false));
            assertThat(s.requiredMissing()).containsExactly("React");
            assertThat(s.slotMatch()).isTrue();
        }

        @Test @DisplayName("우대 기술(Docker)은 태그에 안 나옴, 시간대 미입력이면 slotMatch false")
        void preferredAndNoSlot() {
            var s = analyze(APPLICANT_B, null, Set.of(), false).summary();
            assertThat(s.requiredHave()).extracting(ApplicantInsight.Have::name).doesNotContain("Docker");
            assertThat(s.requiredMissing()).doesNotContain("Docker");
            assertThat(s.slotMatch()).isFalse();
        }
    }

    @Nested @DisplayName("배지")
    class Badges {
        @Test @DisplayName("B: Java 1·Spring Boot 0이지만 팀이 둘 다 충족 → 팀이 충족 중")
        void coveredByTeam() {
            assertThat(analyze(APPLICANT_B, null, Set.of(), false).badges())
                    .containsExactly(ApplicantBadge.COVERED_BY_TEAM);
        }

        @Test @DisplayName("A: React가 팀도 부족 → 배지 없음 (카드의 '필수 미보유' 태그로 보임)")
        void applicantA() {
            assertThat(analyze(APPLICANT_A, null, Set.of(), false).badges()).isEmpty();
        }

        @Test @DisplayName("팀이 채우는 것과 못 채우는 것이 섞이면 배지 없음")
        void mixed() {
            // Spring 없음(팀 충족) + React 없음(팀 부족)
            assertThat(analyze(skills("JAVA:2"), null, Set.of(), false).badges()).isEmpty();
        }

        @Test @DisplayName("필수 기술을 전부 요구 레벨 이상 → 배지 없음 (우대 Docker 부족은 무관)")
        void none() {
            assertThat(analyze(skills("JAVA:2 SPRING:2 REACT:2"), null, Set.of(), false).badges()).isEmpty();
        }

        @Test @DisplayName("정원 찬 역할 → ROLE_FULL (다른 배지와 함께)")
        void roleFull() {
            assertThat(analyze(APPLICANT_B, null, Set.of(), true).badges())
                    .containsExactly(ApplicantBadge.COVERED_BY_TEAM, ApplicantBadge.ROLE_FULL);
            assertThat(analyze(APPLICANT_A, null, Set.of(), true).badges())
                    .containsExactly(ApplicantBadge.ROLE_FULL);
        }
    }

    @Nested @DisplayName("추가 보유 기술 (extraSkills)")
    class Extra {
        @Test @DisplayName("요구 기술이 아닌 것만, 레벨 높은 순 → 이름")
        void extra() {
            var e = analyze(Map.of(3L, 3, 5L, 2, 6L, 4), null, Set.of(), false).extraSkills(); // React는 요구 기술
            assertThat(e).containsExactly(
                    new ApplicantInsight.ExtraSkill(6, "Figma", 4), new ApplicantInsight.ExtraSkill(5, "AWS", 2));
        }

        @Test @DisplayName("예시표 A·B는 요구 기술만 있어서 비어 있음")
        void empty() {
            assertThat(analyze(APPLICANT_A, null, Set.of(), false).extraSkills()).isEmpty();
        }
    }

    @Nested @DisplayName("추천 이유 (상세 전용)")
    class Reasons {
        @Test @DisplayName("B: 필수 React → 우대 Docker 순서, 6h라 시간 이유 없음, 관심 분야 불일치")
        void applicantB() {
            var reasons = analyze(APPLICANT_B, new Availability(6, slots("WEEKEND")), Set.of("AI"), false).reasons();
            assertThat(reasons).extracting(Reason::sentence).containsExactly(
                    "팀에 부족한 필수 기술을 채워요: React", "팀에 부족한 우대 기술을 채워요: Docker");
        }

        @Test @DisplayName("A: Docker 1은 요구 2 미만이라 '올려 줘요', 시간·관심 분야도 맞음")
        void applicantA() {
            var reasons = analyze(APPLICANT_A, new Availability(10, slots("WEEKEND")), Set.of("WEB"), false).reasons();
            assertThat(reasons).extracting(Reason::type).containsExactly(
                    Reason.Type.PREFERRED_RAISED, Reason.Type.TIME_FIT, Reason.Type.INTEREST_MATCH);
            assertThat(reasons.get(0).sentence()).isEqualTo("우대 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요): Docker");
        }

        @ParameterizedTest(name = "프로젝트 AI·WEB, 지원자 {0} → 관심 분야 이유 {1}")
        @CsvSource({
                "AI|WEB|GAME, true",
                "AI,          true",    // 하나만 겹쳐도 이유로 보여줌 (점수는 50)
                "GAME,        false",
        })
        void interestReason(String interests, boolean expected) {
            var reasons = calc.analyze(EXAMPLE_REQS, List.of(LEADER), Map.of(), NAMES, PROJECT_TIME, null,
                    Set.of("AI", "WEB"), Set.of(interests.split("\\|")), false).reasons();
            assertThat(reasons.stream().anyMatch(r -> r.type() == Reason.Type.INTEREST_MATCH)).isEqualTo(expected);
        }

        @Test @DisplayName("같은 종류 기술은 한 이유로 묶음")
        void grouped() {
            var two = calc.analyze(EXAMPLE_REQS, List.of(skills("JAVA:3")), skills("SPRING:2 REACT:3"), NAMES,
                    PROJECT_TIME, null, Set.of("WEB"), Set.of(), false).reasons();
            assertThat(two.get(0).sentence()).isEqualTo("팀에 부족한 필수 기술을 채워요: React·Spring Boot");
        }

        @ParameterizedTest(name = "h={0}, 시간대={1} → 시간 이유 {2}")
        @CsvSource({
                "10, WEEKEND,         true",
                "12, WEEKDAY_EVENING, true",
                "9,  WEEKEND,         false", // 시간 부족
                "10, WEEKDAY_DAY,     false", // 시간대 안 겹침
        })
        void timeFit(int h, String slot, boolean expected) {
            var reasons = analyze(Map.of(), new Availability(h, slots(slot)), Set.of(), false).reasons();
            assertThat(reasons.stream().anyMatch(r -> r.type() == Reason.Type.TIME_FIT)).isEqualTo(expected);
        }

        @Test @DisplayName("가능 시간 미입력이면 시간 이유 없음")
        void noTime() {
            assertThat(analyze(Map.of(), new Availability(null, slots("WEEKEND")), Set.of(), false).reasons()).isEmpty();
        }

        @Test @DisplayName("팀이 이미 다 채운 프로젝트: 기술 이유 없음, 전부 ALREADY_COVERED")
        void fullyCovered() {
            var full = calc.analyze(EXAMPLE_REQS, List.of(skills("JAVA:3 SPRING:3 REACT:3 DOCKER:3")), APPLICANT_A,
                    NAMES, PROJECT_TIME, null, Set.of("WEB"), Set.of(), false);
            assertThat(full.reasons()).isEmpty();
            assertThat(full.skills()).allMatch(s -> s.effect() == SkillEffect.ALREADY_COVERED);
        }
    }

    @Test @DisplayName("입력 검사: 요구 기술 없음·레벨 범위 밖이면 예외")
    void validation() {     // 잘못된 입력이면 에러가 나야 통과
        assertThatIllegalArgumentException().isThrownBy(() ->
                calc.analyze(List.of(), List.of(LEADER), APPLICANT_A, NAMES, PROJECT_TIME, null, Set.of("WEB"), Set.of(), false));
        assertThatIllegalArgumentException().isThrownBy(() ->
                calc.analyze(EXAMPLE_REQS, List.of(LEADER), Map.of(1L, 5), NAMES, PROJECT_TIME, null, Set.of("WEB"), Set.of(), false));
    }

    @Test @DisplayName("이름이 없는 기술은 #id로 표시")
    void unknownName() {
        var s = calc.analyze(EXAMPLE_REQS, List.of(LEADER), APPLICANT_B, Map.of(), PROJECT_TIME, null, Set.of("WEB"), Set.of(), false);
        assertThat(s.reasons().get(0).sentence()).isEqualTo("팀에 부족한 필수 기술을 채워요: #3");
    }
}
