package com.commitmate.backend.collab;

import com.commitmate.backend.collab.dto.MeetingCreateRequest;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.MyTeamResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 모임 시간 정하기 (팀장만): 추가 / 하루만 삭제 / 앞으로 모두 삭제. 시간을 바꾸려면 삭제하고 새로 추가한다.
 *
 * <p>공통 규칙: 이미 끝난 모임은 그대로 두고 아직 안 끝난 모임만 지운다 → 달력의 지난 기록이 실제와 같게 남는다.
 */
@Service
@RequiredArgsConstructor
public class TeamMeetingService {

    /** 남은 모임이 있는 것만 센다 (지난 기록은 제외) */
    static final int MAX_MEETINGS = 10;

    private final TeamService teamService;
    private final TeamMeetingRepository meetingRepository;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    /** 같은 요청이 동시에 두 번 와서 유니크 제약에 막히면 다시 한다 → 먼저 들어간 모임이 보여서 500 대신 409가 된다 */
    public void create(Long projectId, Long userId, MeetingCreateRequest request) {
        try {
            transactionTemplate.executeWithoutResult(status -> createOnce(projectId, userId, request));
        } catch (DataIntegrityViolationException sameMeetingRace) {
            transactionTemplate.executeWithoutResult(status -> createOnce(projectId, userId, request));
        }
    }

    private void createOnce(Long projectId, Long userId, MeetingCreateRequest request) {
        MyTeamResponse.ProjectInfo project = requireLeader(projectId, userId);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate first = request.firstDate();
        TeamMeeting created = new TeamMeeting(projectId, request.startHour(), request.endHour(), first,
                request.weekly() ? null : first, userId, now);
        requireSelectableDate(created, project, now);

        List<TeamMeeting> remaining = meetingRepository.findAllByProjectId(projectId).stream()
                .filter(m -> m.nextDate(now) != null).toList();
        if (remaining.stream().anyMatch(created::overlaps)) {
            throw new CollabException(CollabErrorCode.MEETING_OVERLAP);
        }
        if (remaining.size() >= MAX_MEETINGS) {
            throw new CollabException(CollabErrorCode.TOO_MANY_MEETINGS);
        }
        meetingRepository.save(joinAdjacent(created, remaining, now));
    }

    /**
     * 바로 이어지는 모임(18~20시 + 20~22시)은 하나로 합친다 → 달력·횟수·삭제가 모두 한 덩어리로 움직인다.
     * 둘 다 매주이거나 같은 날 한 번만일 때만. 합쳐지기 전 날짜의 모임은 원래 시간으로 남긴다.
     */
    private TeamMeeting joinAdjacent(TeamMeeting created, List<TeamMeeting> remaining, LocalDateTime now) {
        TeamMeeting joined = created;
        // 먼저 하는 모임부터 합쳐야 나중에 시작하는 모임 때문에 앞의 날짜가 나뉘지 않는다
        for (TeamMeeting other : remaining.stream().sorted(Comparator.comparing(m -> m.nextDate(now))).toList()) {
            if (!joined.isAdjacentTo(other) || !Objects.equals(joined.getEndsOn(), other.getEndsOn())) continue;
            LocalDate next = other.nextDate(now);
            LocalDate from = next.isAfter(joined.getStartsOn()) ? next : joined.getStartsOn();
            TeamMeeting whole = new TeamMeeting(joined.getProjectId(),
                    Math.min(joined.getStartHour(), other.getStartHour()), Math.max(joined.getEndHour(), other.getEndHour()),
                    from, joined.getEndsOn(), joined.getChosenBy(), now);
            keepUntil(other, from.minusDays(1));
            meetingRepository.flush();   // 지운 행과 첫 날짜·시작 시각이 같을 수 있어 먼저 지운다 (유니크 제약)
            if (joined.endBy(from.minusDays(1))) meetingRepository.save(joined);
            joined = whole;
        }
        return joined;
    }

    /** skipDate가 있으면 그날만 삭제하고, 없으면 앞으로의 모임을 모두 삭제한다 */
    @Transactional
    public void remove(Long projectId, Long meetingId, Long userId, LocalDate skipDate) {
        requireLeader(projectId, userId);
        LocalDateTime now = LocalDateTime.now(clock);
        TeamMeeting meeting = find(projectId, meetingId);
        if (skipDate == null) {
            keepUntil(meeting, meeting.lastFinishedDate(now));
            return;
        }
        if (!meeting.occursOn(skipDate) || meeting.isFinished(skipDate, now)) {
            throw new CollabException(CollabErrorCode.INVALID_MEETING_DATE);
        }
        skip(meeting, skipDate);
    }

    private void keepUntil(TeamMeeting meeting, LocalDate limit) {
        if (limit == null || !meeting.endBy(limit)) meetingRepository.delete(meeting);
    }

    /** date 전까지의 모임과 다음 주부터의 모임으로 나눈다 */
    private void skip(TeamMeeting meeting, LocalDate date) {
        LocalDate resume = date.plusWeeks(1);
        LocalDate originalEnd = meeting.getEndsOn();
        boolean resumes = originalEnd == null || !resume.isAfter(originalEnd);
        boolean hasBefore = meeting.endBy(date.minusDays(1));
        if (hasBefore && resumes) {
            meetingRepository.save(new TeamMeeting(meeting.getProjectId(), meeting.getStartHour(), meeting.getEndHour(),
                    resume, originalEnd, meeting.getChosenBy(), LocalDateTime.now(clock)));
        } else if (resumes) {
            meeting.startFrom(resume);
        } else if (!hasBefore) {
            meetingRepository.delete(meeting);
        }
    }

    /** 첫 모임은 아직 시작 안 한 시각이어야 하고, 이번 주나 다음 주여야 한다. 시작 전 프로젝트는 시작하는 주가 기준 */
    private void requireSelectableDate(TeamMeeting meeting, MyTeamResponse.ProjectInfo project, LocalDateTime now) {
        LocalDate first = meeting.getStartsOn();
        LocalDate today = now.toLocalDate();
        LocalDate base = today.isBefore(project.startDate()) ? project.startDate() : today;
        boolean started = !first.atTime(meeting.getStartHour(), 0).isAfter(now);
        if (started || first.isBefore(project.startDate()) || first.isAfter(project.endDate())
                || first.isAfter(TeamMeeting.mondayOf(base).plusDays(13))) {
            throw new CollabException(CollabErrorCode.INVALID_MEETING_DATE);
        }
    }

    private TeamMeeting find(Long projectId, Long meetingId) {
        return meetingRepository.findById(meetingId)
                .filter(m -> m.getProjectId().equals(projectId))
                .orElseThrow(() -> new CollabException(CollabErrorCode.MEETING_NOT_FOUND));
    }

    private MyTeamResponse.ProjectInfo requireLeader(Long projectId, Long userId) {
        MyTeamResponse myTeam = teamService.findMyTeam(projectId, userId)
                .orElseThrow(() -> new CollabException(CollabErrorCode.NOT_TEAM_MEMBER));
        if (!myTeam.leader()) {
            throw new CollabException(CollabErrorCode.LEADER_ONLY);
        }
        return myTeam.project();
    }
}
