package com.commitmate.backend.application;

import com.commitmate.backend.project.ProjectApplications;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * ProjectApplications(B-6)의 구현. 프로젝트 모듈이 마감·수정·삭제할 때 지원서 쪽 처리를 여기서 한다.
 * ApplicationRepository만 쓰므로 ProjectService ↔ ApplicationService 순환 참조가 생기지 않는다.
 * 트랜잭션은 부르는 쪽(ProjectManageService)의 것을 그대로 탄다.
 */
@Component
@RequiredArgsConstructor
public class ProjectApplicationsAdapter implements ProjectApplications {

    private final ApplicationRepository applicationRepository;

    @Override
    public boolean existsByRole(Long roleId) {
        return applicationRepository.existsByRole_Id(roleId);
    }

    /** ApplicationService.rejectRemainingPending(C-3 정원 충족 마감)과 같은 처리 */
    @Override
    public int rejectPending(Long projectId) {
        List<Application> pending = applicationRepository.findByProject_IdAndStatus(projectId, ApplicationStatus.PENDING);
        pending.forEach(Application::reject);
        return pending.size();
    }

    @Override
    public void deleteAll(Long projectId) {
        applicationRepository.deleteByProject_Id(projectId);
    }
}
