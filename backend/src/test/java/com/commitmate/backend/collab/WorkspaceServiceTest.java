package com.commitmate.backend.collab;

import com.commitmate.backend.collab.dto.*;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.*;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 협업 공간 서비스. H2 + 진짜 저장소, 오늘은 서울 2026-12-17(목) 13:05로 고정.
 * 팀장 민준 + 팀원 하은이 있는 프로젝트 P와, 팀장 혼자인 프로젝트 SOLO, 하은이 속하지 않은 OTHER.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TeamService.class, UserService.class, SkillService.class, WorkspaceService.class,
        LinkCategoryService.class,
        WorkspaceServiceTest.ClockConfig.class})
@DisplayName("협업 공간 서비스")
class WorkspaceServiceTest {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @TestConfiguration
    static class ClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(ZonedDateTime.of(2026, 12, 17, 13, 5, 0, 0, SEOUL).toInstant(), SEOUL);
        }
    }

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamService teamService;
    @Autowired WorkspaceService workspaceService;
    @Autowired LinkCategoryService linkCategoryService;
    @Autowired Clock clock;

    Long leader, member, outsider;
    Long p, solo, other;

    @BeforeEach
    void setUp() {
        leader = saveUser("leader@test.com", "김민준");
        member = saveUser("member@test.com", "최하은");
        outsider = saveUser("out@test.com", "외부인");
        p = saveProjectWithTeam(leader, "캠퍼스 중고마켓 웹");
        solo = saveProjectWithTeam(leader, "혼자 프로젝트");
        other = saveProjectWithTeam(outsider, "다른 팀");
        teamService.addMember(p, member, SkillCategory.FRONTEND, LocalDateTime.now(clock));
        em.flush();
        em.clear();
    }

    @Test @DisplayName("팀원이 아니면 모든 기능이 403 COLLAB_001")
    void outsiderForbidden() {
        assertNotMember(() -> workspaceService.getWorkspace(p, outsider));
        assertNotMember(() -> workspaceService.addLink(p, outsider, new LinkRequest("GitHub", "https://github.com", null)));
        assertNotMember(() -> workspaceService.checkIn(p, outsider));
        assertNotMember(() -> workspaceService.getAvailability(p, outsider));
        assertNotMember(() -> workspaceService.updateMyAvailability(p, outsider, new AvailabilityUpdateRequest("0".repeat(105))));
    }

    @Test @DisplayName("목록: 팀원이 2명 이상인 팀만, 이름·링크 수·오늘 체크인 수·가능 시간 안 적은 수")
    void listOnlyFormedTeams() {
        workspaceService.addLink(p, member, new LinkRequest("GitHub 저장소", "https://github.com/team/repo", null));
        workspaceService.checkIn(p, leader);
        workspaceService.updateMyAvailability(p, leader, new AvailabilityUpdateRequest("1".repeat(105)));

        List<WorkspaceSummaryResponse> list = workspaceService.getMyWorkspaces(leader);

        assertThat(list).extracting(w -> w.project().id()).containsExactly(p);
        WorkspaceSummaryResponse card = list.getFirst();
        assertThat(card.leader()).isTrue();
        assertThat(card.members()).extracting(MemberResponse::name).containsExactly("김민준", "최하은");
        assertThat(card.linkCount()).isEqualTo(1);
        assertThat(card.todayCheckedIn()).isEqualTo(1);
        assertThat(card.missingAvailabilityCount()).isEqualTo(1);
        assertThat(card.meetings()).isEmpty();
    }

    @Test @DisplayName("링크 카테고리: 팀원이 만들고, 링크를 옮기고, 삭제하면 안의 링크는 미분류로 남는다")
    void linkCategories() {
        Long dev = linkCategoryService.add(p, member, new LinkCategoryRequest(" 개발 ")).id();
        Long docs = linkCategoryService.add(p, leader, new LinkCategoryRequest("문서")).id();
        Long link = workspaceService.addLink(p, leader, new LinkRequest("저장소", "https://github.com/team/repo", dev)).id();
        workspaceService.editLink(p, link, member, new LinkRequest("회의록", "https://notion.so/a", docs));
        linkCategoryService.rename(p, dev, leader, new LinkCategoryRequest("코드"));
        flushAndClear();

        WorkspaceResponse workspace = workspaceService.getWorkspace(p, member);
        assertThat(workspace.linkCategories()).extracting(LinkCategoryResponse::name).containsExactly("코드", "문서");
        assertThat(workspace.links()).containsExactly(new LinkResponse(link, "회의록", "https://notion.so/a", docs, leader));

        linkCategoryService.delete(p, docs, member);
        flushAndClear();
        workspace = workspaceService.getWorkspace(p, leader);
        assertThat(workspace.linkCategories()).extracting(LinkCategoryResponse::name).containsExactly("코드");
        assertThat(workspace.links()).singleElement().extracting(LinkResponse::categoryId).isNull();
    }

    @Test @DisplayName("링크 카테고리: 같은 이름·미분류는 409, 10개까지, 다른 팀 것은 404, 팀원이 아니면 403")
    void linkCategoryRules() {
        Long api = linkCategoryService.add(p, leader, new LinkCategoryRequest("API")).id();
        for (String name : List.of("API", "api ", "미분류")) {
            assertCode(CollabErrorCode.DUPLICATE_LINK_CATEGORY, () -> linkCategoryService.add(p, leader, new LinkCategoryRequest(name)));
        }
        linkCategoryService.rename(p, api, leader, new LinkCategoryRequest("api"));   // 자기 이름은 대소문자만 바꿔도 된다
        assertCode(CollabErrorCode.LINK_CATEGORY_NOT_FOUND, () -> linkCategoryService.delete(other, api, outsider));
        assertCode(CollabErrorCode.LINK_CATEGORY_NOT_FOUND,
                () -> workspaceService.addLink(other, outsider, new LinkRequest("x", "https://a.com", api)));
        assertNotMember(() -> linkCategoryService.add(p, outsider, new LinkCategoryRequest("침입")));
        assertNotMember(() -> workspaceService.editLink(p, 1L, outsider, new LinkRequest("x", "https://a.com", null)));

        for (int i = 2; i <= 10; i++) linkCategoryService.add(p, leader, new LinkCategoryRequest("카테고리 " + i));
        assertCode(CollabErrorCode.TOO_MANY_LINK_CATEGORIES, () -> linkCategoryService.add(p, leader, new LinkCategoryRequest("열한째")));
    }

    @Test @DisplayName("링크: 추가한 순서로 보이고, 다른 팀원도 삭제할 수 있다. http(s)가 아니면 400")
    void links() {
        LinkResponse github = workspaceService.addLink(p, leader, new LinkRequest(" 우리 저장소 ", " https://github.com/team/repo ", null));
        workspaceService.addLink(p, member, new LinkRequest("Discord", "https://discord.gg/abc", null));

        assertThat(github.title()).isEqualTo("우리 저장소");
        assertThat(github.url()).isEqualTo("https://github.com/team/repo");
        assertThat(workspaceService.getWorkspace(p, member).links()).extracting(LinkResponse::title)
                .containsExactly("우리 저장소", "Discord");

        workspaceService.deleteLink(p, github.id(), member);
        assertThat(workspaceService.getWorkspace(p, leader).links()).extracting(LinkResponse::title).containsExactly("Discord");

        assertThatThrownBy(() -> workspaceService.addLink(p, leader, new LinkRequest("x", "javascript:alert(1)", null)))
                .isInstanceOf(CollabException.class).extracting("errorCode").isEqualTo(CollabErrorCode.INVALID_LINK);
        assertThatThrownBy(() -> workspaceService.deleteLink(other, github.id(), outsider))
                .isInstanceOf(CollabException.class).extracting("errorCode").isEqualTo(CollabErrorCode.LINK_NOT_FOUND);
    }

    @Test @DisplayName("출석: 하루 한 번만 남고, 이번 주(월~일) 기록과 서울 시각으로 보인다")
    void checkIn() {
        AttendanceResponse.Record first = workspaceService.checkIn(p, member);
        AttendanceResponse.Record again = workspaceService.checkIn(p, member);

        assertThat(again).isEqualTo(first);
        assertThat(first.date()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(first.checkedAt()).isEqualTo(OffsetDateTime.of(2026, 12, 17, 13, 5, 0, 0, ZoneOffset.ofHours(9)));

        AttendanceResponse week = workspaceService.getWorkspace(p, leader).attendance();
        assertThat(week.weekStart()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(week.today()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(week.records()).extracting(AttendanceResponse.Record::userId).containsExactly(member);
    }

    @Test @DisplayName("가능 시간: 저장·덮어쓰기, 안 적은 팀원은 null, 형식이 틀리면 400")
    void availability() {
        String slots = slotsWith(3, 20, 22);
        workspaceService.updateMyAvailability(p, member, new AvailabilityUpdateRequest("0".repeat(105)));
        workspaceService.updateMyAvailability(p, member, new AvailabilityUpdateRequest(slots));
        em.flush();
        em.clear();

        AvailabilityResponse result = workspaceService.getAvailability(p, leader);
        assertThat(result.members()).extracting(AvailabilityResponse.Member::name).containsExactly("김민준", "최하은");
        assertThat(result.members().get(0).slots()).isNull();
        assertThat(result.members().get(1).slots()).isEqualTo(slots);

        assertThatThrownBy(() -> workspaceService.updateMyAvailability(p, member, new AvailabilityUpdateRequest("1".repeat(104))))
                .isInstanceOf(CollabException.class).extracting("errorCode").isEqualTo(CollabErrorCode.INVALID_SLOTS);
        assertThatThrownBy(() -> workspaceService.updateMyAvailability(p, member, new AvailabilityUpdateRequest("2".repeat(105))))
                .isInstanceOf(CollabException.class).extracting("errorCode").isEqualTo(CollabErrorCode.INVALID_SLOTS);
    }

    // ---------- 도우미 ----------

    static void assertNotMember(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.NOT_TEAM_MEMBER);
    }

    /** dayOfWeek(월=0)의 [from, to)시만 가능한 slots */
    static String slotsWith(int dayOfWeek, int from, int to) {
        char[] chars = "0".repeat(105).toCharArray();
        for (int hour = from; hour < to; hour++) chars[dayOfWeek * 15 + (hour - 9)] = '1';
        return new String(chars);
    }

    void flushAndClear() {
        em.flush();
        em.clear();
    }

    static void assertCode(CollabErrorCode code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(CollabException.class).extracting("errorCode").isEqualTo(code);
    }

    Long saveUser(String email, String name) {
        User user = new User(email, "encoded-password", name);
        em.persist(user);
        return user.getId();
    }

    Long saveProjectWithTeam(Long leaderId, String title) {
        LocalDate deadline = LocalDate.now(clock).plusDays(7);
        Project project = Project.builder()
                .leaderId(leaderId)
                .title(title)
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 3);
        project.addRole(SkillCategory.FRONTEND, 1);
        Skill required = new Skill("Req-" + title, SkillCategory.BACKEND);
        em.persist(required);   // project_skill이 FK로 가리키므로 먼저 저장
        project.addSkill(required, true, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, leaderId, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        return project.getId();
    }
}
