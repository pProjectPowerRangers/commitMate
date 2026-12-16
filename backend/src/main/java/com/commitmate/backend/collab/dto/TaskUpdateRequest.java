package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 할 일 수정: 제목·담당자·마감일을 통째로 보낸다. 담당자·마감일을 비우려면 null.
 * version: 화면이 받은 할 일의 version 그대로. 그 사이 다른 팀원이 고쳤으면 409 COLLAB_013
 */
public record TaskUpdateRequest(
        @NotBlank @Size(max = 50) String title,
        Long assigneeId,
        LocalDate dueDate,
        @NotNull Long version
) {
}