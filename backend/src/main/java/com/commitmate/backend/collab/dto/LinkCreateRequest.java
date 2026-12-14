package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 링크 추가. 제목은 팀이 자유롭게 정한다 (예: "GitHub 저장소", "우리 Discord") */
public record LinkCreateRequest(
        @NotBlank @Size(max = 50) String title,
        @NotBlank @Size(max = 500) String url
) {
}
