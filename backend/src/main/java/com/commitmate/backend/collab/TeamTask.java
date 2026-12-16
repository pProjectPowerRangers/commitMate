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

    /**
     * 낙관적 락 번호. 고칠 때마다 JPA가 1씩 올리고, UPDATE·DELETE에 "where version = 읽었을 때 번호"를 붙인다.
     * long(기본값 0) + NOT NULL: ddl-auto: update가 이미 행이 있는 테이블에 컬럼을 더할 때 기존 행이 0으로 채워지게
     * (Long이면 기존 행이 null로 남아 그 행은 영영 수정이 안 됨)
     */
    @Version
    @Column(nullable = false)
    private long version;

    /** 새 할 일은 항상 "할 일"(TODO) 상태로 시작한다 */
    public TeamTask(Long projectId, String title, Long assigneeId, LocalDate dueDate, Long createdBy) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.title = Objects.requireNonNull(title, "title");
        this.assigneeId = assigneeId;
        this.dueDate = dueDate;
        this.status = TaskStatus.TODO;
        this.createdBy = Objects.requireNonNull(createdBy, "createdBy");
    }

    /**
     * 화면이 받아 갔던 번호와 지금 번호가 다르면 그 사이에 누가 고친 것 → 409 COLLAB_013.
     * HTTP 요청은 매번 새로 읽기 때문에 @Version만으로는 "화면을 연 뒤 남이 고친 것"을 못 잡는다. 그래서 번호를 직접 비교한다.
     */
    public void checkVersion(long seenVersion) {
        if (this.version != seenVersion) {
            throw new CollabException(CollabErrorCode.TASK_CONFLICT);
        }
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