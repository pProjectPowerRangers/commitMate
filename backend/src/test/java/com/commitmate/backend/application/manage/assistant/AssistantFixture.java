package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.application.manage.CombinationFinder;
import com.commitmate.backend.application.manage.TeamBoard;
import com.commitmate.backend.application.manage.dto.BalanceResponse;
import com.commitmate.backend.matching.CoverageCalculator;
import com.commitmate.backend.matching.MatchingCalculator;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.SkillRequirement;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.SkillCategory;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.commitmate.backend.matching.TimeSlot.WEEKDAY_EVENING;
import static com.commitmate.backend.matching.TimeSlot.WEEKEND;
import static com.commitmate.backend.skill.SkillCategory.BACKEND;
import static com.commitmate.backend.skill.SkillCategory.DEVOPS;
import static com.commitmate.backend.skill.SkillCategory.FRONTEND;

/**
 * 도우미 테스트가 같이 쓰는 팀. 이름은 지어낸 것.
 *
 * <p>요구: Java·Spring Boot·React·Docker 전부 필수 레벨 2. 팀장이 Java만 해서 지금 커버리지 25.
 * <pre>
 *       역할       채우는 기술            혼자 합류   가능 시간
 * A1    백엔드     Spring Boot, React    75        평일 저녁
 * A2    백엔드     Spring Boot, React    75        주말, 평일 저녁
 * A3    DevOps    Docker                50        주말
 * A4    프론트     React                 50        주말
 * </pre>
 * 혼자서는 A1·A2가 가장 높지만 둘을 같이 뽑으면 75 그대로다. A1+A3이나 A2+A3이면 100.
 */
final class AssistantFixture {

    private AssistantFixture() {}

    static final long JAVA = 1, SPRING = 2, REACT = 3, DOCKER = 4;

    static final CombinationFinder FINDER =
            new CombinationFinder(new MatchingService(new MatchingCalculator(), new CoverageCalculator()));

    static TeamBoard board() {
        return new TeamBoard(
                new BalanceResponse(12L, new BalanceResponse.Coverage(25, false),
                        List.of(skill(2L, "Spring Boot", 0, "MISSING"), skill(3L, "React", 0, "MISSING"),
                                skill(4L, "Docker", 0, "MISSING"), skill(1L, "Java", 2, "FULFILLED")),
                        List.of(new BalanceResponse.RoleRow(1L, "BACKEND", "백엔드", 3, 1, 2, "OPEN"),
                                new BalanceResponse.RoleRow(2L, "FRONTEND", "프론트엔드", 1, 0, 1, "OPEN"),
                                new BalanceResponse.RoleRow(3L, "DEVOPS", "DevOps", 1, 0, 1, "OPEN")),
                        List.of(), 4, null),
                List.of(new SkillRequirement(JAVA, 2, true), new SkillRequirement(SPRING, 2, true),
                        new SkillRequirement(REACT, 2, true), new SkillRequirement(DOCKER, 2, true)),
                List.of(Map.of(JAVA, 2)),
                List.of("팀장하늘"),
                List.of(person(301, "김바다", BACKEND, 2, Map.of(SPRING, 2, REACT, 2), 71, 67, 75, 12, Set.of(WEEKDAY_EVENING),
                                List.of("Spring Boot", "React"), List.of("Java", "Docker")),
                        person(302, "김바다솔", BACKEND, 2, Map.of(SPRING, 2, REACT, 2), 68, 67, 75, 6, Set.of(WEEKEND, WEEKDAY_EVENING),
                                List.of("Spring Boot", "React"), List.of("Java", "Docker")),
                        person(303, "이산들", DEVOPS, 1, Map.of(DOCKER, 3), 44, 33, 50, 10, Set.of(WEEKEND),
                                List.of("Docker"), List.of("Java", "Spring Boot", "React")),
                        person(304, "박노을", FRONTEND, 1, Map.of(REACT, 3), 52, 33, 50, 15, Set.of(WEEKEND),
                                List.of("React"), List.of("Java", "Spring Boot", "Docker"))));
    }

    private static BalanceResponse.SkillRow skill(Long id, String name, int teamMax, String status) {
        return new BalanceResponse.SkillRow(id, name, "REQUIRED", 3, 2, teamMax, teamMax * 50, status, List.of());
    }

    private static TeamBoard.Candidate person(long id, String name, SkillCategory role, int remaining, Map<Long, Integer> skills,
                                              int match, int contribution, int coverageAfter, int hours, Set<TimeSlot> slots,
                                              List<String> fills, List<String> missing) {
        return new TeamBoard.Candidate(id, name, role, remaining, skills, match, contribution, coverageAfter, hours, slots, fills, missing);
    }
}
