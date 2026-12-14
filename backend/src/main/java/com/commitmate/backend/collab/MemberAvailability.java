package com.commitmate.backend.collab;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 팀원 한 명의 주간 가능 시간 (매주 반복). 프로젝트·회원마다 한 줄.
 *
 * <p>slots는 '0'과 '1'로 된 105글자: 요일 7개(월=0) × 9~23시 15칸. 칸 번호 = 요일 × 15 + (시 − 9).
 * 한 칸은 그 시각부터 1시간이다 (23시 칸 = 23:00~24:00).
 */
@Entity
@Table(
        name = "team_availability",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_team_availability_project_user",
                columnNames = {"project_id", "user_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberAvailability {

    public static final int DAYS = 7;
    public static final int FIRST_HOUR = 9;
    public static final int HOURS = 15;            // 9시 ~ 23시
    public static final int LENGTH = DAYS * HOURS; // 105

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = LENGTH, columnDefinition = "char(" + LENGTH + ")")
    private String slots;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public MemberAvailability(Long projectId, Long userId, String slots, LocalDateTime now) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.userId = Objects.requireNonNull(userId, "userId");
        change(slots, now);
    }

    public void change(String slots, LocalDateTime now) {
        if (!isValid(slots)) {
            throw new CollabException(CollabErrorCode.INVALID_SLOTS);
        }
        this.slots = slots;
        this.updatedAt = Objects.requireNonNull(now, "now");
    }

    public static boolean isValid(String slots) {
        return slots != null && slots.length() == LENGTH && slots.chars().allMatch(c -> c == '0' || c == '1');
    }

    /** dayOfWeek(월=0)의 [startHour, endHour) 시간을 모두 비워 뒀는지 */
    public boolean covers(int dayOfWeek, int startHour, int endHour) {
        for (int hour = startHour; hour < endHour; hour++) {
            if (slots.charAt(dayOfWeek * HOURS + (hour - FIRST_HOUR)) != '1') return false;
        }
        return true;
    }
}
