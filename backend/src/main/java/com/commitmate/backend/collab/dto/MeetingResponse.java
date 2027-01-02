package com.commitmate.backend.collab.dto;

import com.commitmate.backend.collab.MemberAvailability;
import com.commitmate.backend.collab.TeamMeeting;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 팀 모임 하나와, 지금 가능 시간 기준으로 그 시간이 모두 되는 팀원 번호(조회 때 계산).
 *
 * @param endsOn   null이면 계속 매주, startsOn과 같으면 한 번만
 * @param nextDate 아직 안 끝난 가장 가까운 모임 날짜. null이면 남은 모임이 없는 지난 기록 (달력에만 보인다)
 */
public record MeetingResponse(Long id, int dayOfWeek, int startHour, int endHour,
                              LocalDate startsOn, LocalDate endsOn, LocalDate nextDate, List<Long> attendeeIds) {

    public static MeetingResponse of(TeamMeeting meeting, List<MemberAvailability> filled,
                                     LocalDate projectEnd, LocalDateTime now) {
        LocalDate next = meeting.nextDate(now);
        if (next != null && next.isAfter(projectEnd)) next = null;
        List<Long> attendees = filled.stream()
                .filter(a -> a.covers(meeting.getDayOfWeek(), meeting.getStartHour(), meeting.getEndHour()))
                .map(MemberAvailability::getUserId)
                .sorted()
                .toList();
        return new MeetingResponse(meeting.getId(), meeting.getDayOfWeek(), meeting.getStartHour(), meeting.getEndHour(),
                meeting.getStartsOn(), meeting.getEndsOn(), next, attendees);
    }
}
