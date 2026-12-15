package com.commitmate.backend.application;

import com.commitmate.backend.project.ProjectApplications;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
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
    private final ApplicationEventPublisher eventPublisher;    // C-8 일괄 거절 알림

    @Override
    public boolean existsByRole(Long roleId) {
        return applicationRepository.existsByRole_Id(roleId);
    }

    /**
     * ApplicationService.rejectRemainingPending(C-3 정원 충족 마감)과 같은 처리.
     * 수정으로 정원 충족·직접 마감·자정 자동 마감 세 경우가 여기로 온다. 모두 project.close() 다음이라
     * 알림은 bulkRejected = true ("모집이 마감됐어요"). 프로젝트 삭제는 이 메서드가 아니라 deleteAll이라 알림 없음 (C-8 한계)
     */
    @Override
    public int rejectPending(Long projectId) {
        List<Application> pending = applicationRepository.findByProject_IdAndStatus(projectId, ApplicationStatus.PENDING);
        pending.forEach(application -> {
            application.reject();
            eventPublisher.publishEvent(ApplicationEvents.rejected(application, true));    // C-8, 부르는 쪽 트랜잭션 안
        });
        return pending.size();
    }

    /** 삭제는 거절을 거치지 않아 알림이 없다. 보내도 링크가 404라서 이번엔 "알려진 한계"로 둔다 (C-8, #104 우주 합의) */
    @Override
    public void deleteAll(Long projectId) {
        applicationRepository.deleteByProject_Id(projectId);
    }
}
