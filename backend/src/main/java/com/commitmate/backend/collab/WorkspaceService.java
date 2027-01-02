package com.commitmate.backend.collab;

import com.commitmate.backend.collab.dto.*;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.MyTeamResponse;
import com.commitmate.backend.team.dto.TeamMemberResponse;
import com.commitmate.backend.user.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 협업 공간: 링크 모음, 출석 체크, 가능 시간(일정 맞추기), 팀 모임 보기(정하기는 TeamMeetingService), 진행 단계(F14), 할 일(F9).
 *
 * <p>모든 기능은 그 프로젝트 팀의 팀원(팀장 포함)만 쓸 수 있다. 아니면 403 COLLAB_001.
 * 팀·회원 정보는 TeamService·UserService를 통해서만 읽는다 (다른 모듈 Repository 직접 호출 금지).
 * 날짜·시각은 서울 기준 Clock (TimeConfig).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceService {

    /** 목록에는 팀장 말고 팀원이 한 명 이상 있는(팀이 꾸려진) 프로젝트만 보인다 */
    static final int MIN_TEAM_SIZE = 2;
    static final int MAX_LINKS = 30;
    static final int MAX_TASKS = 100;
    private static final String UNKNOWN_NAME = "알 수 없음";

    private final TeamService teamService;
    private final UserService userService;
    private final TeamLinkRepository linkRepository;
    private final LinkCategoryRepository linkCategoryRepository;
    private final AttendanceRepository attendanceRepository;
    private final MemberAvailabilityRepository availabilityRepository;
    private final TeamMeetingRepository meetingRepository;
    private final ProjectProgressRepository progressRepository;
    private final TeamTaskRepository taskRepository;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    // ---------- 목록 ----------

    /** 내가 속한 팀 중 팀이 꾸려진 프로젝트의 협업 공간 카드. 마이페이지 "소속 팀"과 같은 순서(최근 합류 먼저) */
    public List<WorkspaceSummaryResponse> getMyWorkspaces(Long userId) {
        List<MyTeamResponse> teams = teamService.getMyTeams(userId).stream()
                .filter(team -> team.memberCount() >= MIN_TEAM_SIZE)
                .toList();
        if (teams.isEmpty()) return List.of();

        List<Long> projectIds = teams.stream().map(team -> team.project().id()).toList();
        Map<Long, List<TeamMemberResponse>> membersByProject = new HashMap<>();
        for (Long projectId : projectIds) {
            membersByProject.put(projectId, teamService.getMembers(projectId));
        }
        Map<Long, String> names = userService.getNames(membersByProject.values().stream()
                .flatMap(List::stream).map(TeamMemberResponse::userId).collect(Collectors.toSet()));

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        Map<Long, Long> linkCounts = toCountMap(linkRepository.countGroupByProjectId(projectIds));
        Map<Long, Long> checkedIn = toCountMap(attendanceRepository.countGroupByProjectIdOn(projectIds, today));
        Map<Long, List<MemberAvailability>> availabilities = availabilityRepository.findAllByProjectIdIn(projectIds).stream()
                .collect(Collectors.groupingBy(MemberAvailability::getProjectId));
        Map<Long, List<TeamMeeting>> meetings = meetingRepository.findAllByProjectIdIn(projectIds).stream()
                .collect(Collectors.groupingBy(TeamMeeting::getProjectId));

        return teams.stream().map(team -> {
            Long projectId = team.project().id();
            List<TeamMemberResponse> members = membersByProject.get(projectId);
            List<MemberAvailability> filled = onlyMembers(availabilities.getOrDefault(projectId, List.of()), members);
            return new WorkspaceSummaryResponse(
                    team.project(),
                    team.leader(),
                    team.myRole(),
                    toMemberResponses(members, names),
                    checkedIn.getOrDefault(projectId, 0L).intValue(),
                    linkCounts.getOrDefault(projectId, 0L).intValue(),
                    toMeetingResponses(meetings.getOrDefault(projectId, List.of()), filled, team.project(), now).stream()
                            .filter(m -> m.nextDate() != null).toList(),
                    members.size() - filled.size());
        }).toList();
    }

    // ---------- 한눈에 보기 ----------

    public WorkspaceResponse getWorkspace(Long projectId, Long userId) {
        MyTeamResponse myTeam = teamService.findMyTeam(projectId, userId)
                .orElseThrow(() -> new CollabException(CollabErrorCode.NOT_TEAM_MEMBER));
        List<TeamMemberResponse> members = teamService.getMembers(projectId);
        Map<Long, String> names = userService.getNames(members.stream().map(TeamMemberResponse::userId).toList());

        List<LinkResponse> links = linkRepository.findAllByProjectIdOrderByIdAsc(projectId).stream()
                .map(LinkResponse::from).toList();
        List<LinkCategoryResponse> linkCategories = linkCategoryRepository.findAllByProjectIdOrderByIdAsc(projectId).stream()
                .map(LinkCategoryResponse::from).toList();
        List<MemberAvailability> filled = onlyMembers(availabilityRepository.findAllByProjectId(projectId), members);
        List<MeetingResponse> meetings = toMeetingResponses(meetingRepository.findAllByProjectId(projectId), filled,
                myTeam.project(), LocalDateTime.now(clock));
        List<TaskResponse> tasks = taskRepository.findAllByProjectIdOrderByIdAsc(projectId).stream()
                .map(TaskResponse::from).toList();

        return new WorkspaceResponse(myTeam.project(), userId, myTeam.leader(),
                toMemberResponses(members, names), links, linkCategories, meetings, getWeekAttendance(projectId), getProgress(projectId),
                tasks);
    }

    // ---------- 링크 ----------

    @Transactional
    public LinkResponse addLink(Long projectId, Long userId, LinkRequest request) {
        requireMember(projectId, userId);
        String url = requireUrl(request);
        requireCategory(projectId, request.categoryId());
        if (linkRepository.countByProjectId(projectId) >= MAX_LINKS) {
            throw new CollabException(CollabErrorCode.TOO_MANY_LINKS);
        }
        TeamLink link = linkRepository.save(new TeamLink(projectId, request.title().strip(), url, request.categoryId(), userId));
        return LinkResponse.from(link);
    }

    /** 팀원 누구나 제목·주소·카테고리를 통째로 바꾼다 */
    @Transactional
    public LinkResponse editLink(Long projectId, Long linkId, Long userId, LinkRequest request) {
        requireMember(projectId, userId);
        TeamLink link = findLink(projectId, linkId);
        String url = requireUrl(request);
        requireCategory(projectId, request.categoryId());
        link.edit(request.title().strip(), url, request.categoryId());
        return LinkResponse.from(link);
    }

    /** 팀원 누구나 삭제할 수 있다 (추가한 사람만이 아님) */
    @Transactional
    public void deleteLink(Long projectId, Long linkId, Long userId) {
        requireMember(projectId, userId);
        linkRepository.delete(findLink(projectId, linkId));
    }

    private TeamLink findLink(Long projectId, Long linkId) {
        return linkRepository.findByIdAndProjectId(linkId, projectId)
                .orElseThrow(() -> new CollabException(CollabErrorCode.LINK_NOT_FOUND));
    }

    private static String requireUrl(LinkRequest request) {
        String url = request.url().strip();
        if (!isHttpUrl(url)) {
            throw new CollabException(CollabErrorCode.INVALID_LINK);
        }
        return url;
    }

    /** 카테고리는 없어도 되지만(미분류), 있으면 이 팀의 것이어야 한다 */
    private void requireCategory(Long projectId, Long categoryId) {
        if (categoryId != null && !linkCategoryRepository.existsByIdAndProjectId(categoryId, projectId)) {
            throw new CollabException(CollabErrorCode.LINK_CATEGORY_NOT_FOUND);
        }
    }

    static boolean isHttpUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        boolean scheme = (lower.startsWith("https://") && lower.length() > 8) || (lower.startsWith("http://") && lower.length() > 7);
        return scheme && url.chars().noneMatch(Character::isWhitespace);
    }

    // ---------- 출석 ----------

    /** 오늘 체크인. 이미 했으면 그 기록을 그대로 돌려준다 (두 번 눌러도, 동시에 눌러도 한 번만 남음) */
    @Transactional(propagation = Propagation.SUPPORTS)   // 트랜잭션은 retryFirstSave가 직접 연다
    public AttendanceResponse.Record checkIn(Long projectId, Long userId) {
        return retryFirstSave(() -> {
            requireMember(projectId, userId);
            LocalDateTime now = LocalDateTime.now(clock);
            Attendance attendance = attendanceRepository.findByProjectIdAndUserIdAndAttendedOn(projectId, userId, now.toLocalDate())
                    .orElseGet(() -> attendanceRepository.save(new Attendance(projectId, userId, now)));
            return toRecord(attendance);
        });
    }

    private AttendanceResponse getWeekAttendance(Long projectId) {
        LocalDate today = LocalDate.now(clock);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<AttendanceResponse.Record> records = attendanceRepository
                .findAllByProjectIdAndAttendedOnBetweenOrderByCheckedAtAsc(projectId, weekStart, weekStart.plusDays(6)).stream()
                .map(this::toRecord).toList();
        return new AttendanceResponse(weekStart, today, records);
    }

    private AttendanceResponse.Record toRecord(Attendance attendance) {
        return new AttendanceResponse.Record(attendance.getUserId(), attendance.getAttendedOn(),
                attendance.getCheckedAt().atZone(clock.getZone()).toOffsetDateTime());
    }

    // ---------- 가능 시간 ----------

    public AvailabilityResponse getAvailability(Long projectId, Long userId) {
        requireMember(projectId, userId);
        List<TeamMemberResponse> members = teamService.getMembers(projectId);
        Map<Long, String> names = userService.getNames(members.stream().map(TeamMemberResponse::userId).toList());
        Map<Long, String> slotsByUser = availabilityRepository.findAllByProjectId(projectId).stream()
                .collect(Collectors.toMap(MemberAvailability::getUserId, MemberAvailability::getSlots));
        return new AvailabilityResponse(members.stream()
                .map(m -> new AvailabilityResponse.Member(m.userId(), names.getOrDefault(m.userId(), UNKNOWN_NAME),
                        m.leader(), slotsByUser.get(m.userId())))
                .toList());
    }

    @Transactional(propagation = Propagation.SUPPORTS)   // 트랜잭션은 retryFirstSave가 직접 연다
    public void updateMyAvailability(Long projectId, Long userId, AvailabilityUpdateRequest request) {
        retryFirstSave(() -> {
            requireMember(projectId, userId);
            LocalDateTime now = LocalDateTime.now(clock);
            availabilityRepository.findByProjectIdAndUserId(projectId, userId)
                    .ifPresentOrElse(
                            availability -> availability.change(request.slots(), now),
                            () -> availabilityRepository.save(new MemberAvailability(projectId, userId, request.slots(), now)));
            return null;
        });
    }

    // ---------- 진행 단계 ----------

    /** 저장한 적 없는 팀은 기본 6단계의 첫 단계로 보여 준다 */
    private ProgressResponse getProgress(Long projectId) {
        return progressRepository.findByProjectId(projectId)
                .map(ProgressResponse::from)
                .orElseGet(ProgressResponse::defaults);
    }

    /** 팀장만. 단계 목록과 지금 단계를 통째로 저장한다 (처음이면 새로 만들고, 있으면 덮어쓴다) */
    @Transactional(propagation = Propagation.SUPPORTS)   // 트랜잭션은 retryFirstSave가 직접 연다
    public ProgressResponse updateProgress(Long projectId, Long userId, ProgressUpdateRequest request) {
        return retryFirstSave(() -> updateProgressOnce(projectId, userId, request));
    }

    private ProgressResponse updateProgressOnce(Long projectId, Long userId, ProgressUpdateRequest request) {
        MyTeamResponse myTeam = teamService.findMyTeam(projectId, userId)
                .orElseThrow(() -> new CollabException(CollabErrorCode.NOT_TEAM_MEMBER));
        if (!myTeam.leader()) {
            throw new CollabException(CollabErrorCode.STAGE_LEADER_ONLY);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        ProjectProgress progress = progressRepository.findByProjectId(projectId)
                .map(existing -> {
                    existing.change(request.stages(), request.currentIndex(), userId, now);
                    return existing;
                })
                .orElseGet(() -> progressRepository.save(
                        new ProjectProgress(projectId, request.stages(), request.currentIndex(), userId, now)));
        return ProgressResponse.from(progress);
    }

    // ---------- 할 일 ----------

    /** 팀원 누구나. 담당자는 이 팀 팀원만(없어도 됨), 팀마다 100개까지. 새 할 일은 TODO로 시작 */
    @Transactional
    public TaskResponse addTask(Long projectId, Long userId, TaskCreateRequest request) {
        requireMember(projectId, userId);
        requireAssignee(projectId, request.assigneeId());
        if (taskRepository.countByProjectId(projectId) >= MAX_TASKS) {
            throw new CollabException(CollabErrorCode.TOO_MANY_TASKS);
        }
        TeamTask task = taskRepository.save(
                new TeamTask(projectId, request.title().strip(), request.assigneeId(), request.dueDate(), userId));
        return TaskResponse.from(task);
    }

    /**
     * 팀원 누구나. 제목·담당자·마감일을 통째로 바꾼다 (상태는 그대로). 담당자 규칙은 만들 때와 같다.
     * 화면이 본 version과 지금 version이 다르면 그 사이 누가 고친 것 → 덮어쓰지 않고 409 COLLAB_013
     */
    @Transactional
    public TaskResponse editTask(Long projectId, Long taskId, Long userId, TaskUpdateRequest request) {
        requireMember(projectId, userId);
        requireAssignee(projectId, request.assigneeId());
        TeamTask task = findTask(projectId, taskId);
        task.checkVersion(request.version());   // 1. 화면을 연 뒤 다른 요청이 고쳤는지 (몇 초~몇 분 차이)
        task.edit(request.title().strip(), request.assigneeId(), request.dueDate());
        flushTask();                            // 2. 같은 순간에 겹친 요청은 @Version이 UPDATE에서 잡는다 (몇 ms 차이)
        return TaskResponse.from(task);         //    flush 뒤라 올라간 version이 응답에 담긴다
    }

    /** 팀원 누구나 상태를 바꾼다 (담당자만이 아님) */
    @Transactional
    public TaskResponse changeTaskStatus(Long projectId, Long taskId, Long userId, TaskStatusRequest request) {
        requireMember(projectId, userId);
        TeamTask task = findTask(projectId, taskId);
        task.changeStatus(request.status());
        flushTask();   // 상태는 version을 받지 않는다(← → 버튼 한 번이라 덮어써도 잃는 게 없음). 같은 순간 겹침만 409
        return TaskResponse.from(task);
    }

    /** 팀원 누구나 지울 수 있다 (링크와 같음) */
    @Transactional
    public void deleteTask(Long projectId, Long taskId, Long userId) {
        requireMember(projectId, userId);
        taskRepository.delete(findTask(projectId, taskId));
        flushTask();   // 지우는 순간 다른 요청이 고치고 있었으면 409 (DELETE에도 version 조건이 붙음)
    }

    /** 담당자는 없어도 되지만, 있으면 이 팀 팀원이어야 한다. 아니면 400 COLLAB_011 */
    private void requireAssignee(Long projectId, Long assigneeId) {
        if (assigneeId != null && !teamService.isMember(projectId, assigneeId)) {
            throw new CollabException(CollabErrorCode.INVALID_ASSIGNEE);
        }
    }

    /**
     * 변경을 지금 DB에 보내서, @Version 충돌을 이 메서드 안에서 409로 바꾼다.
     * flush 없이 두면 충돌이 커밋 때(서비스 밖) 나서 공통 핸들러의 Exception 그물에 걸려 500이 된다.
     * (C의 ApplicationExceptionHandler는 application·project 패키지에만 적용돼 협업 공간엔 안 걸린다)
     */
    private void flushTask() {
        try {
            taskRepository.flush();
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new CollabException(CollabErrorCode.TASK_CONFLICT);
        }
    }

    private TeamTask findTask(Long projectId, Long taskId) {
        return taskRepository.findByIdAndProjectId(taskId, projectId)
                .orElseThrow(() -> new CollabException(CollabErrorCode.TASK_NOT_FOUND));
    }

    // ---------- 공통 ----------

    /**
     * "없으면 만들고, 있으면 고친다"를 트랜잭션 하나로 실행하고, 처음 저장이 겹쳐 유니크 제약에 막히면 딱 한 번 다시 한다.
     *
     * <p>왜 필요한가: 행이 없을 때 두 요청이 동시에 오면 둘 다 "없음"을 보고 INSERT → 한쪽은 유니크 위반(DataIntegrityViolationException).
     * 그대로 두면 500이다 (MySQL에서 8개 동시 요청 시 약 80%가 500, docs/troubleshooting/collab-concurrency.md).
     *
     * <p>왜 "다시 하기"인가: 다시 시작한 트랜잭션은 먼저 들어간 행을 보고 "있으면 고친다" 길로 간다 → 사용자에겐 그냥 성공.
     * 같은 트랜잭션 안에서는 다시 읽을 수 없다(예외가 난 트랜잭션은 롤백만 가능). 그래서 트랜잭션을 TransactionTemplate으로 직접 연다
     * (C-6 ApplicationService.approve()와 같은 방식, 그래서 이 메서드들은 SUPPORTS).
     *
     * <p>테스트처럼 바깥 트랜잭션이 이미 있으면 그 안에 합류한다 (다시 하기는 의미 없지만 동작은 같다).
     */
    private <T> T retryFirstSave(Supplier<T> work) {
        try {
            return transactionTemplate.execute(status -> work.get());
        } catch (DataIntegrityViolationException firstInsertRace) {
            // 다른 요청이 방금 같은 행을 만들었다 → 한 번 더 하면 그 행을 고친다. 또 실패하면 진짜 문제라 그대로 던진다
            return transactionTemplate.execute(status -> work.get());
        }
    }

    private void requireMember(Long projectId, Long userId) {
        if (!teamService.isMember(projectId, userId)) {
            throw new CollabException(CollabErrorCode.NOT_TEAM_MEMBER);
        }
    }

    /** 팀을 떠난 사람이 남긴 가능 시간은 계산에서 뺀다 */
    private static List<MemberAvailability> onlyMembers(List<MemberAvailability> all, List<TeamMemberResponse> members) {
        Set<Long> memberIds = members.stream().map(TeamMemberResponse::userId).collect(Collectors.toSet());
        return all.stream().filter(a -> memberIds.contains(a.getUserId())).toList();
    }

    /** 남은 모임을 가까운 순으로, 지난 기록은 그 뒤에 */
    private static List<MeetingResponse> toMeetingResponses(List<TeamMeeting> meetings, List<MemberAvailability> filled,
                                                            MyTeamResponse.ProjectInfo project, LocalDateTime now) {
        return meetings.stream()
                .map(m -> MeetingResponse.of(m, filled, project.endDate(), now))
                .sorted(Comparator.comparing(MeetingResponse::nextDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(MeetingResponse::startsOn)
                        .thenComparing(MeetingResponse::startHour))
                .toList();
    }

    private static List<MemberResponse> toMemberResponses(List<TeamMemberResponse> members, Map<Long, String> names) {
        return members.stream()
                .map(m -> new MemberResponse(m.userId(), names.getOrDefault(m.userId(), UNKNOWN_NAME), m.role(), m.leader()))
                .toList();
    }

    private static Map<Long, Long> toCountMap(List<Object[]> rows) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }
}