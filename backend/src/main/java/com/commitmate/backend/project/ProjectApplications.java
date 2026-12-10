package com.commitmate.backend.project;

/**
 * 프로젝트 모듈이 지원서(application 모듈)에 시킬 일 (B-6).
 *
 * <p>왜 ApplicationService를 바로 부르지 않나: ApplicationService가 이미 ProjectService를 쓰고 있어서
 * 반대로도 부르면 두 빈이 서로를 기다리는 순환 참조가 된다. 그래서 프로젝트 모듈은 "필요한 일"만 이 인터페이스로 적어 두고,
 * 실제 구현(ProjectApplicationsAdapter)은 application 모듈이 ApplicationRepository만 써서 만든다.
 */
public interface ProjectApplications {

    /** 이 역할을 가리키는 지원서가 있는지 (상태 무관). 있으면 역할을 지울 수 없다 */
    boolean existsByRole(Long roleId);

    /** 모집이 마감될 때 검토 중(PENDING) 지원서를 전부 거절한다. 거절한 개수를 돌려준다 */
    int rejectPending(Long projectId);

    /** 프로젝트를 지우기 전에 그 프로젝트의 지원서를 전부 지운다 */
    void deleteAll(Long projectId);
}
