package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 진행 단계 저장 (팀장만). 목록 전체와 지금 단계 번호를 한 번에 보낸다.
 * 개수·글자 수·번호 범위 검사는 ProjectProgress.change가 한다 (어기면 400 COLLAB_009).
 */
public record ProgressUpdateRequest(
        @NotNull List<@NotNull String> stages,   // 목록 안의 null도 막는다 (안 막으면 이름을 다듬다가 500)
        @NotNull Integer currentIndex
) {
}