package com.commitmate.backend.collab;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 출석 체크 한 번. 한 사람은 한 프로젝트에서 하루에 한 번만 체크인한다 (프로젝트·회원·날짜 유니크).
 * 날짜·시각은 서울 기준 (TimeConfig의 Clock).
 */
@Entity
@Table(
        name = "team_attendance",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_team_attendance_project_user_date",
                columnNames = {"project_id", "user_id", "attended_on"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Attendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "attended_on", nullable = false)
    private LocalDate attendedOn;

    @Column(name = "checked_at", nullable = false)
    private LocalDateTime checkedAt;

    public Attendance(Long projectId, Long userId, LocalDateTime checkedAt) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.checkedAt = Objects.requireNonNull(checkedAt, "checkedAt");
        this.attendedOn = checkedAt.toLocalDate();
    }
}
