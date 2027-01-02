package com.commitmate.backend.collab;

import com.commitmate.backend.collab.dto.AvailabilityUpdateRequest;
import com.commitmate.backend.collab.dto.MeetingCreateRequest;
import com.commitmate.backend.collab.dto.MeetingResponse;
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
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

/**
 * 모임 추가·삭제. 처음 시각은 2027-01-06(수) 12:00, 프로젝트는 2026-12-21 ~ 2027-02-28.
 * 매주 화 20~22시 모임이 12/22부터 있고, 이번 주 화요일(1/5) 모임은 이미 끝났다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TeamService.class, UserService.class, SkillService.class, WorkspaceService.class,
        TeamMeetingService.class, MeetingTimeMigration.class})
@DisplayName("팀 모임")
class TeamMeetingServiceTest {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final LocalDate START = LocalDate.of(2026, 12, 21);
    static final LocalDate END = LocalDate.of(2027, 2, 28);

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamService teamService;
    @Autowired WorkspaceService workspaceService;
    @Autowired TeamMeetingService meetingService;
    @Autowired TeamMeetingRepository meetingRepository;
    @Autowired MeetingTimeRepository oldRepository;
    @Autowired MeetingTimeMigration migration;
    @MockitoBean Clock clock;

    Long leader, member, p, tuesday;

    @BeforeEach
    void setUp() {
        at(LocalDateTime.of(2027, 1, 6, 12, 0));
        leader = saveUser("leader@test.com", "김민준");
        member = saveUser("member@test.com", "최하은");
        p = saveProject(START, END);
        teamService.addMember(p, member, SkillCategory.FRONTEND, LocalDateTime.now(clock));
        tuesday = meetingRepository.save(new TeamMeeting(p, 20, 22, LocalDate.of(2026, 12, 22), null, leader,
                LocalDateTime.now(clock))).getId();
        sync();
    }

    @Test @DisplayName("화요일을 삭제하고 다음 주 목요일부터 추가하면: 지난 화요일은 남고, 다음 주 목요일부터 매주")
    void changeDay() {
        remove(tuesday, null);
        create(jan(14), 19, 21, true);
        assertThat(dates(jan(1), jan(31))).containsExactly("1/5 20", "1/14 19", "1/21 19", "1/28 19");
    }

    @Test @DisplayName("당일: 모임이 안 끝났으면 오늘 모임도 삭제되고, 끝난 뒤면 남는다")
    void removeOnTheDay() {
        at(LocalDateTime.of(2027, 1, 5, 21, 59));
        remove(tuesday, null);
        assertThat(dates(jan(1), jan(31))).isEmpty();

        Long again = meetingRepository.save(new TeamMeeting(p, 20, 22, jan(5), null, leader, LocalDateTime.now(clock))).getId();
        at(LocalDateTime.of(2027, 1, 5, 22, 0));
        remove(again, null);
        assertThat(dates(jan(1), jan(31))).containsExactly("1/5 20");
    }

    @Test @DisplayName("이번 주 한 번만 추가하면 매주 화요일은 그대로")
    void addOnce() {
        create(jan(9), 14, 16, false);
        assertThat(dates(jan(1), jan(19))).containsExactly("1/5 20", "1/9 14", "1/12 20", "1/19 20");
    }

    @Test @DisplayName("같은 요일·시작 시각이라도 삭제한 뒤에는 다시 추가할 수 있다")
    void addAgainAfterRemove() {
        create(jan(14), 19, 21, true);
        remove(idAt(jan(14)), null);
        create(jan(14), 19, 22, true);
        assertThat(meetings()).filteredOn(m -> m.dayOfWeek() == 3).extracting(MeetingResponse::endHour).containsExactly(22);
    }

    @Test @DisplayName("하루만 삭제하면 그날만 빠지고, 모두 삭제하면 지난 모임만 남는다")
    void skipAndStop() {
        remove(tuesday, jan(12));
        assertThat(dates(jan(1), jan(26))).containsExactly("1/5 20", "1/19 20", "1/26 20");

        remove(idAt(jan(19)), jan(19));
        assertThat(dates(jan(1), jan(26))).containsExactly("1/5 20", "1/26 20");

        remove(idAt(jan(26)), null);
        assertThat(dates(START, END)).containsExactly("12/22 20", "12/29 20", "1/5 20");
        assertThat(workspaceService.getMyWorkspaces(leader).getFirst().meetings()).isEmpty();   // 목록에는 남은 모임만

        assertError(CollabErrorCode.INVALID_MEETING_DATE, () -> meetingService.remove(p, tuesday, leader, jan(5)));
    }

    @Test @DisplayName("고를 수 없는 날짜: 시작 시각이 지난 오늘, 지난 날, 다다음 주, 프로젝트 기간 밖")
    void invalidDates() {
        for (LocalDate date : List.of(jan(4), jan(18))) {
            assertError(CollabErrorCode.INVALID_MEETING_DATE, () -> create(date, 19, 21, true));
        }
        assertError(CollabErrorCode.INVALID_MEETING_DATE, () -> create(jan(6), 12, 14, true));
        create(jan(6), 13, 14, true);

        at(LocalDateTime.of(2027, 2, 24, 12, 0));
        assertError(CollabErrorCode.INVALID_MEETING_DATE, () -> create(LocalDate.of(2027, 3, 1), 19, 21, true));
        assertError(CollabErrorCode.INVALID_MEETING, () -> create(LocalDate.of(2027, 2, 25), 8, 10, true));
    }

    @Test @DisplayName("시작 전 프로젝트는 시작하는 주가 기준")
    void beforeProjectStart() {
        Long later = saveProject(jan(20), END);
        sync();
        assertError(CollabErrorCode.INVALID_MEETING_DATE,
                () -> meetingService.create(later, leader, new MeetingCreateRequest(jan(19), 19, 21, true)));
        meetingService.create(later, leader, new MeetingCreateRequest(jan(21), 19, 21, true));
        sync();
        assertThat(workspaceService.getWorkspace(later, leader).meetings().getFirst().nextDate()).isEqualTo(jan(21));
    }

    @Test @DisplayName("겹치는 시간은 409, 떨어진 시간은 가능. 주 2회가 된다")
    void overlap() {
        assertError(CollabErrorCode.MEETING_OVERLAP, () -> create(jan(12), 21, 23, true));
        assertError(CollabErrorCode.MEETING_OVERLAP, () -> create(jan(12), 20, 22, true));
        create(jan(12), 17, 19, true);
        assertThat(meetings()).filteredOn(m -> m.nextDate() != null).hasSize(2);
    }

    @Test @DisplayName("바로 이어지게 추가하면 그날부터 한 모임이 되고, 지난 모임은 원래 시간 그대로")
    void joinAdjacent() {
        create(jan(12), 18, 20, true);
        assertThat(times(jan(1), jan(19))).containsExactly("1/5 20~22", "1/12 18~22", "1/19 18~22");

        at(LocalDateTime.of(2027, 1, 13, 12, 0));
        create(jan(19), 22, 23, true);   // 다음 주부터 이어지면 그 전 주는 그대로
        assertThat(times(jan(1), jan(26))).containsExactly("1/5 20~22", "1/12 18~22", "1/19 18~23", "1/26 18~23");

        remove(idAt(jan(19)), null);
        assertThat(times(jan(1), jan(31))).containsExactly("1/5 20~22", "1/12 18~22");
    }

    @Test @DisplayName("사이를 채우면 셋이 하나로. 나중에 시작하는 모임과는 그때부터 합친다")
    void joinBothSides() {
        remove(tuesday, jan(12));        // 20~22시는 1/19부터
        create(jan(12), 16, 18, true);
        create(jan(12), 18, 20, true);
        assertThat(times(jan(6), jan(26))).containsExactly("1/12 16~20", "1/19 16~22", "1/26 16~22");
    }

    @Test @DisplayName("한 번만 하는 모임은 같은 날 한 번만 하는 모임하고만 합친다")
    void joinOnce() {
        create(jan(9), 14, 16, false);
        create(jan(9), 16, 17, false);
        create(jan(12), 18, 20, false);   // 매주 20~22시와는 따로
        assertThat(times(jan(6), jan(19))).containsExactly("1/9 14~17", "1/12 18~20", "1/12 20~22", "1/19 20~22");
    }

    @Test @DisplayName("팀장만. 다른 팀의 모임 번호는 404")
    void permissions() {
        assertError(CollabErrorCode.LEADER_ONLY,
                () -> meetingService.create(p, member, new MeetingCreateRequest(jan(14), 19, 21, true)));
        assertError(CollabErrorCode.LEADER_ONLY, () -> meetingService.remove(p, tuesday, member, null));
        Long other = saveProject(START, END);
        sync();
        assertError(CollabErrorCode.MEETING_NOT_FOUND, () -> meetingService.remove(other, tuesday, leader, null));
        assertError(CollabErrorCode.NOT_TEAM_MEMBER, () -> meetingService.remove(other, tuesday, member, null));
    }

    @Test @DisplayName("그 시간이 모두 되는 팀원만 참석자")
    void attendees() {
        workspaceService.updateMyAvailability(p, leader, new AvailabilityUpdateRequest(WorkspaceServiceTest.slotsWith(1, 20, 22)));
        workspaceService.updateMyAvailability(p, member, new AvailabilityUpdateRequest(WorkspaceServiceTest.slotsWith(1, 21, 22)));
        sync();
        assertThat(meetings().getFirst().attendeeIds()).containsExactly(leader);
    }

    @Test @DisplayName("옛 모임 시간은 프로젝트 시작일부터로 옮겨지고, 다시 켜도 되살아나지 않는다")
    void migrate() {
        Long other = saveProject(START, END);
        oldRepository.save(new MeetingTime(other, 3, 19, 21, leader, LocalDateTime.now(clock)));
        sync();

        migration.run(null);
        sync();
        MeetingResponse moved = workspaceService.getWorkspace(other, leader).meetings().getFirst();
        assertThat(moved.startsOn()).isEqualTo(LocalDate.of(2026, 12, 24));
        assertThat(moved.endsOn()).isNull();
        assertThat(oldRepository.count()).isZero();
    }

    // ---------- 도우미 ----------

    void at(LocalDateTime now) {
        given(clock.instant()).willReturn(now.atZone(SEOUL).toInstant());
        given(clock.getZone()).willReturn(SEOUL);
    }

    void create(LocalDate first, int start, int end, boolean weekly) {
        meetingService.create(p, leader, new MeetingCreateRequest(first, start, end, weekly));
        sync();
    }

    void remove(Long meetingId, LocalDate skipDate) {
        meetingService.remove(p, meetingId, leader, skipDate);
        sync();
    }

    List<MeetingResponse> meetings() {
        return workspaceService.getWorkspace(p, leader).meetings();
    }

    /** 달력에 보이는 모임: "월/일 시작시각" */
    List<String> dates(LocalDate from, LocalDate to) {
        List<TeamMeeting> all = meetingRepository.findAllByProjectId(p);
        return from.datesUntil(to.plusDays(1))
                .flatMap(d -> all.stream().filter(m -> m.occursOn(d))
                        .map(m -> d.getMonthValue() + "/" + d.getDayOfMonth() + " " + m.getStartHour()))
                .toList();
    }

    /** 달력에 보이는 모임: "월/일 시작~끝" */
    List<String> times(LocalDate from, LocalDate to) {
        List<TeamMeeting> all = meetingRepository.findAllByProjectId(p);
        return from.datesUntil(to.plusDays(1))
                .flatMap(d -> all.stream().filter(m -> m.occursOn(d)).sorted(Comparator.comparing(TeamMeeting::getStartHour))
                        .map(m -> d.getMonthValue() + "/" + d.getDayOfMonth() + " " + m.getStartHour() + "~" + m.getEndHour()))
                .toList();
    }

    Long idAt(LocalDate date) {
        return meetingRepository.findAllByProjectId(p).stream().filter(m -> m.occursOn(date)).findFirst().orElseThrow().getId();
    }

    void sync() {
        em.flush();
        em.clear();
    }

    static LocalDate jan(int day) {
        return LocalDate.of(2027, 1, day);
    }

    static void assertError(CollabErrorCode code, ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(CollabException.class).extracting("errorCode").isEqualTo(code);
    }

    Long saveUser(String email, String name) {
        User user = new User(email, "encoded-password", name);
        em.persist(user);
        return user.getId();
    }

    Long saveProject(LocalDate start, LocalDate end) {
        String title = "프로젝트-" + System.nanoTime();
        Project project = Project.builder().leaderId(leader).title(title).description("모임 테스트")
                .fields(Set.of(ProjectField.WEB)).deadline(start.minusDays(1)).startDate(start).endDate(end)
                .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 1);
        Skill required = new Skill("Req-" + title, SkillCategory.BACKEND);
        em.persist(required);
        project.addSkill(required, true, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, leader, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        return project.getId();
    }
}
