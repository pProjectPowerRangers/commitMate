package com.commitmate.backend.collab;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 옛 모임 시간 (프로젝트마다 하나). 지금은 {@link TeamMeeting}을 쓰고, 이 표는 {@link MeetingTimeMigration}이 읽기만 한다.
 * dayOfWeek는 월=0 ~ 일=6, 시간은 [startHour, endHour).
 */
@Entity
@Table(name = "team_meeting_time")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MeetingTime {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false, unique = true)
    private Long projectId;

    @Column(name = "day_of_week", nullable = false)
    private int dayOfWeek;

    @Column(name = "start_hour", nullable = false)
    private int startHour;

    @Column(name = "end_hour", nullable = false)
    private int endHour;

    @Column(name = "chosen_by", nullable = false)
    private Long chosenBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public MeetingTime(Long projectId, int dayOfWeek, int startHour, int endHour, Long chosenBy, LocalDateTime now) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        change(dayOfWeek, startHour, endHour, chosenBy, now);
    }

    public void change(int dayOfWeek, int startHour, int endHour, Long chosenBy, LocalDateTime now) {
        if (!isValid(dayOfWeek, startHour, endHour)) {
            throw new CollabException(CollabErrorCode.INVALID_MEETING);
        }
        this.dayOfWeek = dayOfWeek;
        this.startHour = startHour;
        this.endHour = endHour;
        this.chosenBy = Objects.requireNonNull(chosenBy, "chosenBy");
        this.updatedAt = Objects.requireNonNull(now, "now");
    }

    /** 가능 시간 표의 범위(9~24시) 안에서 1시간 이상 */
    public static boolean isValid(int dayOfWeek, int startHour, int endHour) {
        int lastEnd = MemberAvailability.FIRST_HOUR + MemberAvailability.HOURS; // 24
        return dayOfWeek >= 0 && dayOfWeek < MemberAvailability.DAYS
                && startHour >= MemberAvailability.FIRST_HOUR && endHour <= lastEnd && startHour < endHour;
    }
}
