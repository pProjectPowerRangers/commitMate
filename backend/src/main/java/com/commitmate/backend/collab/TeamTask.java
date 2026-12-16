package com.commitmate.backend.collab;

import com.commitmate.backend.common.BaseEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.Objects;

/**
 * 협업 공간 할 일 한 개 (F9). 팀원 누구나 만들고, 상태를 바꾸고, 지운다.
 * 담당자·마감일은 없어도 된다. 링크처럼 Team 엔티티 대신 프로젝트 번호만 들고 있다.
 */
@Entity
@Table(name = "team_task", indexes = @Index(name = "idx_team_task_project", columnList = "project_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TeamTask extends BaseEntity {

    public static final int TITLE_MAX = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(nullable = false, length = TITLE_MAX)
    private String title;

    @Column(name = "assignee_id")
    private Long assigneeId;   // 담당자 없음 = null

    @Column(name = "due_date")
    private LocalDate dueDate; // 마감일 없음 = null

    // 이름(문자열)으로 저장: 나중에 상태를 중간에 추가해도 기존 값의 뜻이 바뀌지 않게
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskStatus status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    /** 새 할 일은 항상 "할 일"(TODO) 상태로 시작한다 */
    public TeamTask(Long projectId, String title, Long assigneeId, LocalDate dueDate, Long createdBy) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.title = Objects.requireNonNull(title, "title");
        this.assigneeId = assigneeId;
        this.dueDate = dueDate;
        this.status = TaskStatus.TODO;
        this.createdBy = Objects.requireNonNull(createdBy, "createdBy");
    }

    public void changeStatus(TaskStatus status) {
        this.status = Objects.requireNonNull(status, "status");
    }

    public void edit(String title, Long assigneeId, LocalDate dueDate) {
        this.title = Objects.requireNonNull(title, "title");
        this.assigneeId = assigneeId;
        this.dueDate = dueDate;
    }
}