package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.ApplicationResponse;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 지원하기·지원 취소 (C-2).
 *
 * <p>역할 나누기: "프로젝트를 봐야 알 수 있는 규칙"(내 프로젝트, 마감, 역할)은 여기서,
 * "지원서 혼자 알 수 있는 규칙"(상태 전이, 동기 500자)은 Application 엔티티에서 검사한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApplicationService {

    private final ApplicationRepository applicationRepository;
    private final ProjectService projectService; // B-1의 "다른 모듈이 프로젝트가 필요할 때 쓰는 입구"
    private final UserRepository userRepository;  // A의 사용자 (#59). 보유 기술 확인용

    /**
     * 프로젝트에 지원한다. 예전에 취소한 지원서가 있으면 새로 만들지 않고 그 행을 다시 PENDING으로 쓴다.
     *
     * @throws com.commitmate.backend.project.ProjectException 프로젝트가 없으면 404
     * @throws ApplyException 내 프로젝트 400, 마감 409, 모집 안 하는 역할 400, 기술 0개 400, 사용자 없음 404,
     *                        이미 지원 409, 거절 이력 409, 동기 오류 400
     */
    @Transactional
    public ApplicationResponse apply(Long userId, Long projectId, ApplicationCreateRequest request) {
        Project project = projectService.getProject(projectId);
        validateApplicable(project, userId);
        ProjectRole role = project.findRole(request.role())
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.ROLE_NOT_RECRUITED));
        // 정원이 찬 역할에도 지원은 받는다 (계산 규칙 결정 3: 점수 계산하고 "정원 초과" 배지만 붙임)
        validateHasSkills(userId);

        LocalDateTime now = LocalDateTime.now();
        Application application = applicationRepository.findByProject_IdAndApplicantId(projectId, userId)
                .map(existing -> reapply(existing, role, request.motivation(), now))
                .orElseGet(() -> Application.submit(project, role, userId, request.motivation(), now));

        try {
            // flush까지 해서 유니크 위반을 이 메서드 안에서 잡는다 (save만 하면 커밋 때 터져서 못 잡음)
            applicationRepository.saveAndFlush(application);
        } catch (DataIntegrityViolationException e) {
            // 같은 사람이 동시에 두 번 눌러서 둘 다 "기존 지원서 없음"을 보고 INSERT한 경우 → DB 유니크가 막음
            throw new ApplyException(ApplyErrorCode.ALREADY_APPLIED);
        }
        return ApplicationResponse.from(application);
    }

    /**
     * 지원을 취소한다. 행을 지우지 않고 상태만 CANCELED (ERD 결정 2).
     *
     * @throws ApplyException 없으면 404, 본인 아니면 403
     * @throws InvalidApplicationStateException PENDING이 아니면 (컨트롤러에서 409)
     */
    @Transactional
    public void cancel(Long userId, Long applicationId) {
        Application application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.APPLICATION_NOT_FOUND));
        if (!application.getApplicantId().equals(userId)) {
            throw new ApplyException(ApplyErrorCode.NOT_APPLICANT);
        }
        application.cancel(); // save 호출 없음: 트랜잭션이 끝날 때 변경 감지(dirty checking)로 UPDATE
    }

    private void validateApplicable(Project project, Long userId) {
        if (project.isLeader(userId)) {
            throw new ApplyException(ApplyErrorCode.OWN_PROJECT);
        }
        // 마감일이 지났는데 자정 마감 작업(2주차)이 아직 안 돈 경우도 막는다. 마감일 당일까지는 지원 가능
        boolean deadlinePassed = project.getDeadline().isBefore(LocalDate.now());
        if (project.getStatus() != ProjectStatus.RECRUITING || deadlinePassed) {
            throw new ApplyException(ApplyErrorCode.PROJECT_NOT_RECRUITING);
        }
    }

    /** 보유 기술이 하나도 없으면 매칭 점수를 낼 수 없어서 지원을 막는다 (C-2 완료 기준 "기술 0개 400") */
    private void validateHasSkills(Long userId) {
        User applicant = userRepository.findById(userId)
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.APPLICANT_NOT_FOUND));
        if (applicant.getSkills().isEmpty()) { // skills는 LAZY라 여기서 SELECT 한 번 더 나감 (트랜잭션 안이라 OK)
            throw new ApplyException(ApplyErrorCode.NO_SKILLS);
        }
    }

    /** 같은 프로젝트에 지원서가 이미 있을 때: 취소했던 것만 재지원 가능 */
    private Application reapply(Application existing, ProjectRole role, String motivation, LocalDateTime now) {
        switch (existing.getStatus()) {
            case PENDING, APPROVED -> throw new ApplyException(ApplyErrorCode.ALREADY_APPLIED);
            case REJECTED -> throw new ApplyException(ApplyErrorCode.REJECTED_BEFORE);
            case CANCELED -> existing.reapply(role, motivation, now);
        }
        return existing;
    }
}
