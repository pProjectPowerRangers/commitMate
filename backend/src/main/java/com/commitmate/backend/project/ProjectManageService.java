package com.commitmate.backend.project;

import com.commitmate.backend.project.dto.ProjectDetailResponse;
import com.commitmate.backend.project.dto.ProjectStatusResponse;
import com.commitmate.backend.project.dto.ProjectUpdateRequest;
import com.commitmate.backend.team.TeamService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 팀장의 모집글 관리: 수정·삭제·상태 변경 + 마감일 자동 마감 (B-6).
 *
 * <p>ProjectService와 나눈 이유: ProjectService는 등록·조회와 "다른 모듈의 입구(getProject)"라서
 * 지원·매칭 쪽 테스트가 많이 가져다 쓴다. 여기에 Clock·지원서 의존을 더하면 그 테스트들의 @Import를 전부 고쳐야 한다.
 *
 * <p>검사 순서는 C-3과 같다: 없음 404 → 팀장 아님 403 → 상태·규칙 409.
 *
 * <p>동시성 (C-6): 모든 메서드가 프로젝트 행을 SELECT ... FOR UPDATE로 먼저 잠근다
 * (승인과 같은 잠금. 승인 lock-mode가 PESSIMISTIC일 때 — 기본값).
 * 잠그지 않으면 "A 정원 줄이기"와 "B 마지막 자리 승인"이 동시에 들어올 때 둘 다 옛 상태를 보고
 * isAllRolesFull()을 false로 판단해서, 정원은 다 찼는데 모집 중 + 검토 중 지원서가 남는다 (MySQL 30판 중 30판 재현).
 * READ COMMITTED: MySQL 기본(REPEATABLE READ)은 처음 읽은 순간의 스냅샷을 계속 보여 줘서,
 * 잠금을 기다린 뒤에도 앞사람이 커밋한 값이 안 보일 수 있다 → 승인(ApplicationService)과 같은 격리 수준으로 맞춘다.
 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)    // 격리 수준은 "다른 트랜잭션이 커밋한 값을 언제부터 볼 수 있나"를 정하는 설정
public class ProjectManageService {

    private final ProjectService projectService;
    private final ProjectRepository projectRepository;
    private final TeamService teamService;
    private final ProjectApplications projectApplications;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;   // B-8 완료 이벤트 → 협업 온도

    /**
     * 모집글을 고친다. 모집 중일 때만 (아니면 409 PROJECT_011).
     * 정원을 줄여서 모든 역할이 꽉 차면 C-3 승인 때처럼 바로 마감하고 남은 지원서를 거절한다.
     */
    public ProjectDetailResponse update(Long userId, Long projectId, ProjectUpdateRequest request) {
        Project project = getProjectAsLeader(userId, projectId);

        project.update(request.title(), request.description(), request.fields(),
                request.deadline(), request.startDate(), request.endDate(),
                request.weeklyHours(), request.timeSlots());
        List<ProjectSkill.Spec> skillSpecs = request.skillSpecs();
        project.replaceSkills(skillSpecs,
                projectService.findSkillsById(skillSpecs.stream().map(ProjectSkill.Spec::skillId).toList()));
        project.replaceRoles(request.roleSpecs(), role -> projectApplications.existsByRole(role.getId()));

        if (project.isAllRolesFull()) {
            closeAndRejectPending(project);
        }
        // save 없음: 꺼낸 엔티티라 변경 감지로 UPDATE, 새 역할·기술은 cascade로 INSERT, 빠진 것은 orphanRemoval로 DELETE
        return projectService.getDetail(projectId);
    }

    /**
     * 프로젝트를 삭제한다. 팀장 말고 팀원이 있으면 409 PROJECT_013.
     *
     * <p>지우는 순서: 지원서 → 팀(팀원 cascade) → 프로젝트(역할·기술·분야·시간대 cascade).
     * 지원서와 팀이 프로젝트를 FK로 가리키고 있어서, 프로젝트부터 지우면 DB가 막는다.
     */
    public void delete(Long userId, Long projectId) {
        Project project = getProjectAsLeader(userId, projectId);
        if (teamService.hasMembersBesidesLeader(projectId)) {
            throw new ProjectException(ProjectErrorCode.HAS_MEMBERS);
        }
        projectApplications.deleteAll(projectId);
        teamService.deleteTeam(projectId);
        projectRepository.delete(project);
    }

    /**
     * 상태를 바꾼다: 마감(RECRUITING → CLOSED) · 시작(CLOSED → IN_PROGRESS) · 완료(IN_PROGRESS → COMPLETED).
     *
     * <ul>
     *   <li>마감: 모집 중이 아니면 409 PROJECT_011 (close()의 기존 규칙). 남은 검토 중 지원서는 거절</li>
     *   <li>시작·완료·RECRUITING으로 되돌리기: 순서가 안 맞으면 409 PROJECT_014</li>
     * </ul>
     */
    public ProjectStatusResponse changeStatus(Long userId, Long projectId, ProjectStatus target) {
        Project project = getProjectAsLeader(userId, projectId);
        int autoRejected = switch (target) {
            case CLOSED -> closeAndRejectPending(project);
            case IN_PROGRESS -> {
                project.start();
                yield 0;
            }
            case COMPLETED -> {
                project.complete(LocalDateTime.now(clock));
                // B-8: 끝까지 함께한 팀원 온도 +0.2. 같은 트랜잭션에서 처리된다 (ProjectCompletedEvent 주석)
                eventPublisher.publishEvent(new ProjectCompletedEvent(project.getId(), project.getCompletedAt()));
                yield 0;
            }
            case RECRUITING -> throw new ProjectException(ProjectErrorCode.INVALID_STATUS_TRANSITION);
        };
        return ProjectStatusResponse.of(project, autoRejected);
    }

    /**
     * 마감일이 지난 모집 중 프로젝트를 전부 마감한다 (매일 자정 ProjectDeadlineScheduler가 부름).
     * 마감일 당일까지는 모집 중이라, 12/10 마감이면 12/11 00:00에 마감된다.
     * C-3 reject() 주석의 TODO대로 남은 검토 중 지원서도 같이 거절한다.
     *
     * @return 마감한 프로젝트 수
     */
    public int closeExpiredProjects() {
        LocalDate today = LocalDate.now(clock);
        List<Project> expired = projectRepository.findByStatusAndDeadlineBefore(ProjectStatus.RECRUITING, today);  // FOR UPDATE
        expired.forEach(this::closeAndRejectPending);
        return expired.size();
    }

    private int closeAndRejectPending(Project project) {
        project.close();
        return projectApplications.rejectPending(project.getId());
    }

    private Project getProjectAsLeader(Long userId, Long projectId) {
        Project project = projectRepository.findByIdForUpdate(projectId)    // 전: projectService.getProject(projectId) >> C-6: 행 잠금 (승인과 한 줄로 서기)
                .orElseThrow(() -> new ProjectException(ProjectErrorCode.PROJECT_NOT_FOUND));   // 없으면 404 PROJECT_001
        if (!project.isLeader(userId)) {
            throw new ProjectException(ProjectErrorCode.NOT_LEADER);   // 403 PROJECT_012
        }
        return project;
    }
}
