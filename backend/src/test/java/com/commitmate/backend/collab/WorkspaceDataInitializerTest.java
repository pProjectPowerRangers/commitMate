package com.commitmate.backend.collab;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.application.ApplicationRepository;
import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.ApprovalLocker;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.collab.dto.AttendanceResponse;
import com.commitmate.backend.collab.dto.TaskResponse;
import com.commitmate.backend.collab.dto.WorkspaceResponse;
import com.commitmate.backend.collab.dto.WorkspaceSummaryResponse;
import com.commitmate.backend.global.config.PasswordConfig;
import com.commitmate.backend.notification.NotificationService;
import com.commitmate.backend.project.review.CollabTemperatureService;
import com.commitmate.backend.project.review.ReviewDataInitializer;
import com.commitmate.backend.project.review.ReviewService;
import com.commitmate.backend.project.review.dto.ReviewRequestResponse;
import com.commitmate.backend.skill.SkillDataInitializer;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserDataInitializer;
import com.commitmate.backend.user.UserRepository;
import com.commitmate.backend.user.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 협업 공간 시드. 테스트 컨텍스트가 뜰 때 기술 → 사용자 → 협업 온도 → 협업 공간 시드가 차례로 이미 한 번 돈다 (실제 서버와 같은 순서).
 * 오늘은 서울 2026-12-17(목) 13:05로 고정 → 이번 주 월요일은 12-14.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, PasswordConfig.class,
        SkillDataInitializer.class, UserDataInitializer.class, ReviewDataInitializer.class, WorkspaceDataInitializer.class,
        ReviewService.class, CollabTemperatureService.class, ProjectService.class, ApplicationService.class, ApprovalLocker.class,
        TeamService.class, UserService.class, SkillService.class, NotificationService.class, WorkspaceService.class,
        WorkspaceDataInitializerTest.ClockConfig.class})
@DisplayName("협업 공간 시드")
class WorkspaceDataInitializerTest {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @TestConfiguration
    static class ClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(ZonedDateTime.of(2026, 12, 17, 13, 5, 0, 0, SEOUL).toInstant(), SEOUL);
        }
    }

    @Autowired EntityManager em;
    @Autowired UserRepository userRepository;
    @Autowired WorkspaceService workspaceService;
    @Autowired NotificationService notificationService;
    @Autowired ReviewService reviewService;
    @Autowired ApplicationRepository applicationRepository;
    @Autowired MemberAvailabilityRepository availabilityRepository;
    @Autowired TeamTaskRepository taskRepository;
    @Autowired AttendanceRepository attendanceRepository;
    @Autowired WorkspaceDataInitializer initializer;

    Long id(String seedId) {
        return userRepository.findByEmail(seedId + WorkspaceDataInitializer.EMAIL_DOMAIN).map(User::getId).orElseThrow();
    }

    WorkspaceSummaryResponse card(String title) {
        return workspaceService.getMyWorkspaces(id("demo-a")).stream()
                .filter(w -> w.project().title().equals(title)).findFirst().orElseThrow();
    }

    WorkspaceResponse main() {
        return workspaceService.getWorkspace(card(WorkspaceDataInitializer.MAIN_TITLE).project().id(), id("demo-a"));
    }

    @Test
    @DisplayName("도우주의 협업 공간 2개: 팀장인 메인 팀(5명)이 맨 위, 다음이 팀원인 팀(3명, 가능 시간 미입력 1명)")
    void workspaceList() {
        assertThat(workspaceService.getMyWorkspaces(id("demo-a")).getFirst().project().title())
                .isEqualTo(WorkspaceDataInitializer.MAIN_TITLE);

        WorkspaceSummaryResponse main = card(WorkspaceDataInitializer.MAIN_TITLE);
        WorkspaceSummaryResponse fresh = card(WorkspaceDataInitializer.NEW_TEAM_TITLE);

        assertThat(main.leader()).isTrue();
        assertThat(main.members()).hasSize(5);
        assertThat(main.linkCount()).isEqualTo(7);
        assertThat(main.missingAvailabilityCount()).isZero();

        assertThat(fresh.leader()).isFalse();
        assertThat(fresh.members()).hasSize(3);
        assertThat(fresh.missingAvailabilityCount()).isEqualTo(1);
        assertThat(fresh.meetings()).isEmpty();
    }

    @Test
    @DisplayName("메인 팀: 진행 단계 '개발', 할 일 18개(완료 6·진행 중 5·할 일 7), 모임 시간 화 20~22시(4명)")
    void mainOverview() {
        WorkspaceResponse workspace = main();

        assertThat(workspace.progress().stages().get(workspace.progress().currentIndex())).isEqualTo("개발");
        assertThat(workspace.links()).hasSize(7).allMatch(link -> link.categoryId() != null);
        Map<TaskStatus, Long> byStatus = workspace.tasks().stream()
                .collect(Collectors.groupingBy(TaskResponse::status, Collectors.counting()));
        assertThat(byStatus).containsEntry(TaskStatus.DONE, 6L)
                .containsEntry(TaskStatus.IN_PROGRESS, 5L)
                .containsEntry(TaskStatus.TODO, 7L);

        assertThat(workspace.meetings().getFirst().dayOfWeek()).isEqualTo(1);
        assertThat(workspace.meetings().getFirst().startHour()).isEqualTo(20);
        assertThat(workspace.meetings().getFirst().attendeeIds())
                .containsExactlyInAnyOrder(id("demo-a"), id("user06"), id("user10"), id("user20"));
    }

    @Test
    @DisplayName("가능 시간: 토 14~16시는 도우주만 비어 있다 → 도우주가 칠하면 5명 전원")
    void saturdayNeedsOnlyDemoA() {
        Long projectId = card(WorkspaceDataInitializer.MAIN_TITLE).project().id();
        List<MemberAvailability> all = availabilityRepository.findAllByProjectIdIn(List.of(projectId));

        assertThat(all).hasSize(5);
        assertThat(all.stream().filter(a -> a.covers(5, 14, 16)).map(MemberAvailability::getUserId))
                .containsExactlyInAnyOrder(id("user06"), id("user10"), id("user20"), id("user27"));
        assertThat(all.stream().filter(a -> a.covers(1, 20, 22))).hasSize(4);
    }

    @Test
    @DisplayName("이번 주 체크인: 월~수는 날마다 3~4명, 오늘(목)은 13:05 전 2명이고 도우주는 비어 있다")
    void attendanceThisWeek() {
        AttendanceResponse attendance = main().attendance();

        assertThat(attendance.weekStart()).isEqualTo(LocalDate.of(2026, 12, 14));
        Map<LocalDate, Long> byDay = attendance.records().stream()
                .collect(Collectors.groupingBy(AttendanceResponse.Record::date, Collectors.counting()));
        assertThat(byDay).containsEntry(LocalDate.of(2026, 12, 14), 4L)
                .containsEntry(LocalDate.of(2026, 12, 15), 4L)
                .containsEntry(LocalDate.of(2026, 12, 16), 3L)
                .containsEntry(LocalDate.of(2026, 12, 17), 2L);
        assertThat(attendance.records())
                .noneMatch(r -> r.date().equals(LocalDate.of(2026, 12, 17)) && r.userId().equals(id("demo-a")));
    }

    @Test
    @DisplayName("도우주에게 읽지 않은 승인 알림 1개 (새 지원 알림은 비동기 알림 리스너가 만들어서 이 테스트에는 없다)")
    void unreadNotification() {
        assertThat(notificationService.countUnread(id("demo-a"))).isEqualTo(1);
    }

    @Test
    @DisplayName("다시 켜도 두 번 들어가지 않는다 (체크인은 빈 날만 채움)")
    void runTwice() throws Exception {
        long tasks = taskRepository.count();
        long checkIns = attendanceRepository.count();

        initializer.run(new DefaultApplicationArguments());
        em.flush();

        assertThat(taskRepository.count()).isEqualTo(tasks);
        assertThat(attendanceRepository.count()).isEqualTo(checkIns);
        assertThat(workspaceService.getMyWorkspaces(id("demo-a"))).hasSize(8);
        assertThat(userRepository.findById(id("demo-a")).orElseThrow().getReviewCount()).isEqualTo(16);
    }

    @Test
    @DisplayName("도우주 협업 온도: 37.0 + 완료 0.2×4 + 칭찬 45개 = 42.3℃, 평가 16건")
    void demoATemperature() {
        em.clear();   // 온도는 DB UPDATE로 바뀌어서 다시 읽는다
        User doa = userRepository.findById(id("demo-a")).orElseThrow();

        assertThat(doa.getTemperature()).isEqualByComparingTo("42.3");
        assertThat(doa.getReviewCount()).isEqualTo(16);
    }

    @Test
    @DisplayName("도우주의 평가할 팀원은 협업 온도 시드의 2명(김민서·이준호)만 남는다")
    void demoAPendingReviewsUnchanged() {
        assertThat(reviewService.requests(id("demo-a")))
                .extracting(ReviewRequestResponse::remaining)
                .containsExactly(2);
    }

    @Test
    @DisplayName("협업 공간 목록: 메인 팀 → 팀원인 팀 → 모집 중인 내 팀 → 완료된 팀 5개 (완료 팀은 오래전 합류라 아래)")
    void listIncludesFinishedTeams() {
        List<String> titles = workspaceService.getMyWorkspaces(id("demo-a")).stream()
                .map(w -> w.project().title()).toList();

        assertThat(titles).hasSize(8);
        assertThat(titles.subList(0, 3)).containsExactly(WorkspaceDataInitializer.MAIN_TITLE,
                WorkspaceDataInitializer.NEW_TEAM_TITLE, WorkspaceDataInitializer.RECRUITING_TITLE);
    }

    @Test
    @DisplayName("도우주가 팀장인 모집 중 프로젝트: 지원자 9명(백엔드 5·프론트엔드 2·DevOps 2), 모두 대기 중")
    void recruitingProjectApplicants() {
        List<Application> applications = applicationRepository.findAll().stream()
                .filter(a -> a.getProject().getTitle().equals(WorkspaceDataInitializer.RECRUITING_TITLE))
                .toList();

        assertThat(applications).hasSize(9);
        assertThat(applications).allSatisfy(a -> {
            assertThat(a.getStatus().name()).isEqualTo("PENDING");
            assertThat(a.getProject().getLeaderId()).isEqualTo(id("demo-a"));
            assertThat(a.getProject().getStatus()).isEqualTo(ProjectStatus.RECRUITING);
        });
        assertThat(applications.stream().filter(a -> a.getRole().getRole().name().equals("BACKEND"))).hasSize(5);
    }
}
