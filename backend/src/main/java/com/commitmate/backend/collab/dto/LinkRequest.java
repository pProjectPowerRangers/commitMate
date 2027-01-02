package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 링크 추가·수정. 제목은 팀이 자유롭게 정한다 (예: "GitHub 저장소", "우리 Discord"). categoryId가 null이면 미분류 */
public record LinkRequest(
        @NotBlank @Size(max = 50) String title,
        @NotBlank @Size(max = 500) String url,
        Long categoryId
) {
}
