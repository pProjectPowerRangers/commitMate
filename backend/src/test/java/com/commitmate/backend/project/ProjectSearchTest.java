package com.commitmate.backend.project;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.common.PageResponse;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.dto.ProjectSearchCondition;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.TeamService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 프로젝트 목록·검색 테스트 (이슈 #14 B-2 완료 기준: QueryDSL 동적 쿼리, 페이징).
 *
 * <p>저장 후 flush·clear 하고 검색해야 1차 캐시가 아닌 실제 쿼리 결과를 확인할 수 있다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class})
class ProjectSearchTest {

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectService projectService;

    private static final LocalDate DEADLINE = LocalDate.now().plusDays(7);
    private static final Pageable FIRST_PAGE = PageRequest.of(0, 20);

    // 기술 번호는 DB가 매기므로 저장한 뒤 채운다 (project_skill이 skill을 FK로 가리킨다)
    private long spring;
    private long react;
    private long docker;

    @BeforeEach
    void saveSkills() {
        spring = saveSkill("Spring Boot");
        react = saveSkill("React");
        docker = saveSkill("Docker");
    }

    @Test
    @DisplayName("조건이 없으면 전체가 최신 등록순으로 나온다")
    void noCondition() {
        Project first = save("첫 번째", "설명", Set.of(ProjectField.WEB), spring);
        Project second = save("두 번째", "설명", Set.of(ProjectField.AI), react);
        Project third = save("세 번째", "설명", Set.of(ProjectField.GAME), docker);
        flushAndClear();

        Page<Project> result = projectRepository.search(ProjectSearchCondition.empty(), FIRST_PAGE);

        assertThat(result.getContent()).extracting(Project::getId)
                .containsExactly(third.getId(), second.getId(), first.getId());
        assertThat(result.getTotalElements()).isEqualTo(3);
    }

    @Test
    @DisplayName("조건 객체가 null이어도 전체를 돌려준다")
    void nullCondition() {
        save("CommitMate", "설명", Set.of(ProjectField.WEB), spring);
        flushAndClear();

        assertThat(projectRepository.search(null, FIRST_PAGE).getTotalElements()).isEqualTo(1);
    }

    @Test
    @DisplayName("keyword는 제목과 설명 둘 다에서 대소문자 없이 찾는다")
    void keyword() {
        Project inTitle = save("CommitMate 팀원 모집", "설명", Set.of(ProjectField.WEB), spring);
        Project inDescription = save("팀 빌딩 서비스", "commitmate 백엔드 구해요", Set.of(ProjectField.WEB), spring);
        save("날씨 앱", "기상청 API", Set.of(ProjectField.MOBILE), react);
        flushAndClear();

        Page<Project> result = search(new ProjectSearchCondition("COMMITMATE", null, null, null));

        assertThat(result.getContent()).extracting(Project::getId)
                .containsExactlyInAnyOrder(inTitle.getId(), inDescription.getId());
    }

    @Test
    @DisplayName("keyword가 공백뿐이면 조건을 걸지 않는다")
    void blankKeyword() {
        save("A", "설명", Set.of(ProjectField.WEB), spring);
        save("B", "설명", Set.of(ProjectField.AI), react);
        flushAndClear();

        assertThat(search(new ProjectSearchCondition("   ", null, null, null)).getTotalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("keyword의 %는 와일드카드가 아니라 글자 그대로 찾는다: \"100%\"로 검색하면 \"1000\"은 안 나온다 (B-11)")
    void keywordEscapesPercent() {
        Project percent = save("참여율 100% 목표", "설명", Set.of(ProjectField.WEB), spring);
        save("상금 1000만원", "설명", Set.of(ProjectField.WEB), spring);
        flushAndClear();

        assertThat(search(new ProjectSearchCondition("100%", null, null, null)).getContent())
                .extracting(Project::getId).containsExactly(percent.getId());
    }

    @Test
    @DisplayName("keyword의 _는 아무 한 글자가 아니라 글자 그대로 찾는다 (B-11)")
    void keywordEscapesUnderscore() {
        Project snake = save("user_id 설계", "설명", Set.of(ProjectField.WEB), spring);
        save("userXid 설계", "설명", Set.of(ProjectField.WEB), spring);
        flushAndClear();

        assertThat(search(new ProjectSearchCondition("user_id", null, null, null)).getContent())
                .extracting(Project::getId).containsExactly(snake.getId());
    }

    @Test
    @DisplayName("keyword의 역슬래시와 이스케이프 문자(!)도 글자 그대로 찾는다 (B-11)")
    void keywordBackslashAndEscapeChar() {
        Project backslash = save("C:\\dev 경로 정리", "설명", Set.of(ProjectField.WEB), spring);
        Project bang = save("Hello!", "설명", Set.of(ProjectField.WEB), spring);
        save("Hello 월드", "C:dev", Set.of(ProjectField.WEB), spring);
        flushAndClear();

        assertThat(search(new ProjectSearchCondition("C:\\dev", null, null, null)).getContent())
                .extracting(Project::getId).containsExactly(backslash.getId());
        assertThat(search(new ProjectSearchCondition("hello!", null, null, null)).getContent())
                .extracting(Project::getId).containsExactly(bang.getId());
    }

    @Test
    @DisplayName("field는 여러 개 주면 하나라도 겹치는 프로젝트가 나오고, 분야가 여러 개여도 한 번만 나온다")
    void field() {
        Project webAi = save("웹+AI", "설명", Set.of(ProjectField.WEB, ProjectField.AI), spring);
        Project ai = save("AI", "설명", Set.of(ProjectField.AI), spring);
        save("게임", "설명", Set.of(ProjectField.GAME), spring);
        flushAndClear();

        Page<Project> result = search(new ProjectSearchCondition(null, List.of(ProjectField.WEB, ProjectField.AI), null, null));

        assertThat(result.getContent()).extracting(Project::getId)
                .containsExactlyInAnyOrder(webAi.getId(), ai.getId());
        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("skillIds는 하나라도 요구하면 나오고, 여러 개가 겹쳐도 중복되지 않으며 total이 정확하다")
    void skillIds() {
        Project springReact = save("풀스택", "설명", Set.of(ProjectField.WEB), spring, react);
        Project reactOnly = save("프론트", "설명", Set.of(ProjectField.WEB), react);
        save("인프라", "설명", Set.of(ProjectField.INFRA), docker);
        flushAndClear();

        Page<Project> result = search(new ProjectSearchCondition(null, null, List.of(spring, react), null));

        assertThat(result.getContent()).extracting(Project::getId)
                .containsExactlyInAnyOrder(springReact.getId(), reactOnly.getId());
        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("recruiting=true면 마감된 프로젝트가 빠지고, false나 null이면 상태와 상관없이 나온다")
    void recruiting() {
        Project open = save("모집 중", "설명", Set.of(ProjectField.WEB), spring);
        Project closed = save("마감", "설명", Set.of(ProjectField.WEB), spring);
        closed.close();
        flushAndClear();

        assertThat(search(new ProjectSearchCondition(null, null, null, true)).getContent())
                .extracting(Project::getId).containsExactly(open.getId());
        assertThat(search(new ProjectSearchCondition(null, null, null, false)).getTotalElements()).isEqualTo(2);
        assertThat(search(new ProjectSearchCondition(null, null, null, null)).getTotalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("recruiting=true면 상태가 RECRUITING이어도 마감일이 지난 프로젝트는 빠지고, 마감일 당일은 나온다")
    void recruitingExcludesDeadlinePassed() {
        LocalDate today = LocalDate.now();
        Project dueToday = save("오늘 마감", "설명", Set.of(ProjectField.WEB), today, spring);
        Project open = save("모집 중", "설명", Set.of(ProjectField.WEB), spring);
        Project passed = save("어제 마감", "설명", Set.of(ProjectField.WEB), today.minusDays(1), spring);
        flushAndClear();

        assertThat(projectRepository.findById(passed.getId()).orElseThrow().getStatus())
                .isEqualTo(ProjectStatus.RECRUITING); // 자정 마감 작업이 아직 안 돈 상태

        assertThat(search(new ProjectSearchCondition(null, null, null, true)).getContent())
                .extracting(Project::getId)
                .containsExactlyInAnyOrder(dueToday.getId(), open.getId());
        assertThat(search(new ProjectSearchCondition(null, null, null, null)).getTotalElements()).isEqualTo(3);
    }

    @Test
    @DisplayName("여러 조건을 같이 주면 모두 만족하는 프로젝트만 나온다 (AND)")
    void combined() {
        Project target = save("CommitMate", "팀 빌딩", Set.of(ProjectField.WEB), spring);
        save("CommitMate 앱", "팀 빌딩", Set.of(ProjectField.MOBILE), spring); // 분야 다름
        save("CommitMate 웹", "팀 빌딩", Set.of(ProjectField.WEB), docker);    // 기술 다름
        Project closed = save("CommitMate 2", "팀 빌딩", Set.of(ProjectField.WEB), spring);
        closed.close();                                                          // 마감
        save("다른 프로젝트", "설명", Set.of(ProjectField.WEB), spring);          // 키워드 다름
        flushAndClear();

        Page<Project> result = search(new ProjectSearchCondition(
                "commitmate", List.of(ProjectField.WEB), List.of(spring), true));

        assertThat(result.getContent()).extracting(Project::getId).containsExactly(target.getId());
    }

    @Test
    @DisplayName("페이징: 5개를 2개씩 나누면 3페이지이고, 두 번째 페이지는 3·4번째로 최신인 프로젝트다")
    void paging() {
        List<Project> saved = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            saved.add(save("프로젝트 " + i, "설명", Set.of(ProjectField.WEB), spring));
        }
        flushAndClear();

        Page<Project> result = projectRepository.search(ProjectSearchCondition.empty(), PageRequest.of(1, 2));

        assertThat(result.getContent()).extracting(Project::getId)
                .containsExactly(saved.get(2).getId(), saved.get(1).getId());
        assertThat(result.getTotalElements()).isEqualTo(5);
        assertThat(result.getTotalPages()).isEqualTo(3);
        assertThat(result.hasNext()).isTrue();
    }

    @Test
    @DisplayName("서비스는 목록 카드 응답으로 바꿔 주고, 남은 자리 합계와 필수 기술 우선 순서가 맞다")
    void serviceResponse() {
        save("CommitMate", "설명", Set.of(ProjectField.WEB, ProjectField.AI), react, spring);
        flushAndClear();

        PageResponse<ProjectSummaryResponse> page = projectService.search(ProjectSearchCondition.empty(), FIRST_PAGE);

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.page()).isZero();
        assertThat(page.hasNext()).isFalse();
        ProjectSummaryResponse card = page.content().getFirst();
        assertThat(card.title()).isEqualTo("CommitMate");
        assertThat(card.fields()).containsExactly(ProjectField.WEB, ProjectField.AI); // enum 선언 순서
        assertThat(card.totalRemaining()).isEqualTo(3); // BACKEND 2 + FRONTEND 1, 팀장 자리는 save()에서 안 채움
        assertThat(card.skills()).extracting(ProjectSummaryResponse.SkillSummary::skillId)
                .containsExactly(react, spring); // 첫 번째 기술만 필수 → 필수 먼저
        assertThat(card.skills()).extracting(ProjectSummaryResponse.SkillSummary::name)
                .containsExactly("React", "Spring Boot");
        assertThat(card.skills().getFirst().required()).isTrue();
    }

    // ---- helpers ----

    private Page<Project> search(ProjectSearchCondition condition) {
        return projectRepository.search(condition, FIRST_PAGE);
    }

    /** 첫 번째 기술은 필수, 나머지는 우대로 넣는다 */
    private Project save(String title, String description, Set<ProjectField> fields, long... skillIds) {
        return save(title, description, fields, DEADLINE, skillIds);
    }

    private Project save(String title, String description, Set<ProjectField> fields, LocalDate deadline, long... skillIds) {
        Project project = Project.builder()
                .leaderId(1L)
                .title(title)
                .description(description)
                .fields(fields)
                .deadline(deadline)
                .startDate(deadline.plusDays(3))
                .endDate(deadline.plusDays(40))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 1);
        for (int i = 0; i < skillIds.length; i++) {
            project.addSkill(em.getReference(Skill.class, skillIds[i]), i == 0, ProjectSkill.DEFAULT_LEVEL);
        }
        return projectRepository.save(project);
    }

    private long saveSkill(String name) {
        Skill skill = new Skill(name, SkillCategory.BACKEND);
        em.persist(skill);
        return skill.getId();
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }
}
