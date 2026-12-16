package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 할 일 수정: 제목·담당자·마감일을 통째로 보낸다. 담당자·마감일을 비우려면 null */
public record TaskUpdateRequest(
        @NotBlank @Size(max = 50) String title,
        Long assigneeId,
        LocalDate dueDate
) {
}