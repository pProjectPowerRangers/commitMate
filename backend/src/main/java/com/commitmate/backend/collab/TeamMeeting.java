package com.commitmate.backend.collab;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;

/**
 * 팀 모임 하나. startsOn부터 endsOn까지 같은 요일에 매주 모인다. 프로젝트마다 여러 개 (개수 = 주 몇 회).
 *
 * <p>모임을 삭제할 때 행을 지우지 않고 endsOn으로 끝낸다 → 이미 지난 모임이 달력에 그대로 남는다.
 * <ul>
 *   <li>endsOn = null: 계속 매주</li>
 *   <li>startsOn = endsOn: 한 번만</li>
 * </ul>
 * startsOn·endsOn은 늘 모임이 있는 날짜라서 요일은 startsOn에서 구한다. 시간은 [startHour, endHour).
 */
@Entity
@Table(
        name = "team_meeting",
        // 버튼을 두 번 눌러 같은 모임이 둘 생기는 것을 막는다
        uniqueConstraints = @UniqueConstraint(
                name = "uk_team_meeting_project_start",
                columnNames = {"project_id", "starts_on", "start_hour"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TeamMeeting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "start_hour", nullable = false)
    private int startHour;

    @Column(name = "end_hour", nullable = false)
    private int endHour;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on")
    private LocalDate endsOn;

    @Column(name = "chosen_by", nullable = false)
    private Long chosenBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public TeamMeeting(Long projectId, int startHour, int endHour, LocalDate startsOn, LocalDate endsOn,
                       Long chosenBy, LocalDateTime now) {
        // 가능 시간 표의 범위(9~24시) 안에서 1시간 이상
        int lastEnd = MemberAvailability.FIRST_HOUR + MemberAvailability.HOURS;
        if (startHour < MemberAvailability.FIRST_HOUR || endHour > lastEnd || startHour >= endHour) {
            throw new CollabException(CollabErrorCode.INVALID_MEETING);
        }
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.startHour = startHour;
        this.endHour = endHour;
        this.startsOn = Objects.requireNonNull(startsOn, "startsOn");
        this.endsOn = endsOn;
        this.chosenBy = Objects.requireNonNull(chosenBy, "chosenBy");
        this.createdAt = Objects.requireNonNull(now, "now");
    }

    /** 월=0 ~ 일=6 (가능 시간 slots와 같은 번호) */
    public int getDayOfWeek() {
        return startsOn.getDayOfWeek().getValue() - 1;
    }

    public boolean occursOn(LocalDate date) {
        return date.getDayOfWeek() == startsOn.getDayOfWeek() && !date.isBefore(startsOn)
                && (endsOn == null || !date.isAfter(endsOn));
    }

    /** 그 날짜의 모임이 끝났는지. 끝난 모임은 지우지 않는다 */
    public boolean isFinished(LocalDate date, LocalDateTime now) {
        return !date.atStartOfDay().plusHours(endHour).isAfter(now);   // 24시까지인 모임도 다음 날 0시로 계산된다
    }

    /** 아직 안 끝난 가장 가까운 모임 날짜. 남은 모임이 없으면 null */
    public LocalDate nextDate(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalDate date = today.isBefore(startsOn) ? startsOn
                : today.with(TemporalAdjusters.nextOrSame(startsOn.getDayOfWeek()));
        if (isFinished(date, now)) date = date.plusWeeks(1);
        return occursOn(date) ? date : null;
    }

    /** 이미 끝난 마지막 모임 날짜. 없으면 null */
    public LocalDate lastFinishedDate(LocalDateTime now) {
        LocalDate date = now.toLocalDate().with(TemporalAdjusters.previousOrSame(startsOn.getDayOfWeek()));
        if (!isFinished(date, now)) date = date.minusWeeks(1);
        if (endsOn != null && date.isAfter(endsOn)) date = endsOn;
        return date.isBefore(startsOn) ? null : date;
    }

    /** limit까지만 남긴다. 남는 모임이 하나도 없으면 false (그때는 행을 지워야 한다) */
    boolean endBy(LocalDate limit) {
        LocalDate last = limit.with(TemporalAdjusters.previousOrSame(startsOn.getDayOfWeek()));
        if (last.isBefore(startsOn)) return false;
        if (endsOn == null || last.isBefore(endsOn)) endsOn = last;
        return true;
    }

    void startFrom(LocalDate date) {
        this.startsOn = date;
    }

    /** 같은 날 같은 시각에 겹치는 모임이 하루라도 있는지 */
    public boolean overlaps(TeamMeeting other) {
        if (startsOn.getDayOfWeek() != other.startsOn.getDayOfWeek()) return false;
        if (startHour >= other.endHour || other.startHour >= endHour) return false;
        return (endsOn == null || !other.startsOn.isAfter(endsOn))
                && (other.endsOn == null || !startsOn.isAfter(other.endsOn));
    }

    /** 같은 요일에 시간이 바로 이어지는지 (날짜 기간은 보지 않는다) */
    boolean isAdjacentTo(TeamMeeting other) {
        return startsOn.getDayOfWeek() == other.startsOn.getDayOfWeek()
                && (endHour == other.startHour || other.endHour == startHour);
    }

    static LocalDate mondayOf(LocalDate date) {
        return date.minus(date.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue(), ChronoUnit.DAYS);
    }
}
