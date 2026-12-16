package com.commitmate.backend.collab;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 프로젝트 진행 상황 (F14): 팀장이 정한 단계 목록과 지금 단계 번호. 프로젝트마다 하나, 저장하면 통째로 덮어쓴다.
 * 행이 없으면 아직 저장한 적 없는 팀이라 기본 6단계의 0번(기획·분석)으로 본다.
 */
@Entity
@Table(name = "team_progress")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectProgress {

    // 프론트 constants의 DEFAULT_STAGES와 같게 유지한다 ("기본 단계로" 버튼)
    public static final List<String> DEFAULT_STAGES = List.of("기획·분석", "설계", "디자인", "개발", "테스트·배포", "완료");
    public static final int MIN_STAGES = 2;
    public static final int MAX_STAGES = 10;
    public static final int NAME_MAX = 20;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false, unique = true)
    private Long projectId;

    // 단계 이름은 별도 테이블(team_progress_stage)에 순서(position)와 함께 저장된다
    @ElementCollection
    @CollectionTable(name = "team_progress_stage", joinColumns = @JoinColumn(name = "progress_id"))
    @OrderColumn(name = "position")
    @Column(name = "name", nullable = false, length = NAME_MAX)
    private List<String> stages = new ArrayList<>();

    @Column(name = "current_index", nullable = false)
    private int currentIndex;

    @Column(name = "changed_by", nullable = false)
    private Long changedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public ProjectProgress(Long projectId, List<String> stages, int currentIndex, Long changedBy, LocalDateTime now) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        change(stages, currentIndex, changedBy, now);
    }

    /**
     * 단계 목록과 지금 단계를 통째로 바꾼다. 규칙에 맞지 않으면 400 COLLAB_009
     */
    public void change(List<String> stages, int currentIndex, Long changedBy, LocalDateTime now) {
        List<String> trimmed = stages.stream().map(String::strip).toList();
        if (!isValid(trimmed, currentIndex)) {
            throw new CollabException(CollabErrorCode.INVALID_PROGRESS);
        }
        // 새 리스트를 대입하지 않고 비운 뒤 채운다: JPA가 관리하는 리스트 객체를 그대로 써야 변경이 제대로 저장된다
        this.stages.clear();
        this.stages.addAll(trimmed);
        this.currentIndex = currentIndex;
        this.changedBy = Objects.requireNonNull(changedBy, "changedBy");
        this.updatedAt = Objects.requireNonNull(now, "now");
    }

    /**
     * 단계 2~10개, 이름은 공백을 뺀 1~20자, 지금 단계 번호는 목록 안
     */
    public static boolean isValid(List<String> stages, int currentIndex) {
        if (stages.size() < MIN_STAGES || stages.size() > MAX_STAGES) {
            return false;
        }
        boolean namesOk = stages.stream().allMatch(name -> !name.isEmpty() && name.length() <= NAME_MAX);
        return namesOk && currentIndex >= 0 && currentIndex < stages.size();
    }
}