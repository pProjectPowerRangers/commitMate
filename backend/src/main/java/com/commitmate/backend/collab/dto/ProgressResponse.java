package com.commitmate.backend.collab.dto;

import com.commitmate.backend.collab.ProjectProgress;

import java.util.List;

/** 진행 단계: 단계 이름 목록(순서대로)과 지금 단계 번호(0부터). 지금 번호보다 앞의 단계는 끝난 것으로 보여 준다 */
public record ProgressResponse(List<String> stages, int currentIndex) {

    public static ProgressResponse from(ProjectProgress progress) {
        // 엔티티의 리스트를 그대로 내보내지 않고 복사한다: 트랜잭션이 끝난 뒤에 읽어도 안전하게
        return new ProgressResponse(List.copyOf(progress.getStages()), progress.getCurrentIndex());
    }

    /** 저장한 적 없는 팀: 기본 6단계의 첫 단계 */
    public static ProgressResponse defaults() {
        return new ProgressResponse(ProjectProgress.DEFAULT_STAGES, 0);
    }
}