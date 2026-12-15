package com.commitmate.backend.application;

import com.commitmate.backend.application.event.ApplicationApprovedEvent;
import com.commitmate.backend.application.event.ApplicationRejectedEvent;
import com.commitmate.backend.application.event.ApplicationSubmittedEvent;
import com.commitmate.backend.application.manage.RoleLabel;
import com.commitmate.backend.project.Project;

/**
 * 지원서 엔티티 → 이벤트(값만 담은 record) 변환 (C-8).
 *
 * <p>ApplicationService와 ProjectApplicationsAdapter 두 곳에서 같은 모양으로 만들려고 한 곳에 모았다.
 * 반드시 트랜잭션 안에서 불러야 한다: project·role이 LAZY라 여기서 꺼낼 때 SELECT가 나갈 수 있다.
 * 이벤트로 나간 뒤에는 값만 남아서 리스너(다른 스레드)가 LAZY를 건드릴 일이 없다.
 */
final class ApplicationEvents {

    private ApplicationEvents() {}

    static ApplicationSubmittedEvent submitted(Application application) {
        Project project = application.getProject();
        return new ApplicationSubmittedEvent(application.getId(), project.getLeaderId(), project.getId(),
                project.getTitle(), RoleLabel.of(application.getRole().getRole()));
    }

    static ApplicationApprovedEvent approved(Application application) {
        Project project = application.getProject();
        return new ApplicationApprovedEvent(application.getId(), application.getApplicantId(), project.getId(),
                project.getTitle());
    }

    static ApplicationRejectedEvent rejected(Application application, boolean bulkRejected) {
        Project project = application.getProject();
        return new ApplicationRejectedEvent(application.getId(), application.getApplicantId(), project.getId(),
                project.getTitle(), bulkRejected);
    }
}
