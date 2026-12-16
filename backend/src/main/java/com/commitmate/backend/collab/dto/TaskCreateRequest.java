package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 할 일 만들기. 담당자(이 팀 팀원)와 마감일("2026-12-20")은 없어도 된다 */
public record TaskCreateRequest(
        @NotBlank @Size(max = 50) String title,
        Long assigneeId,
        LocalDate dueDate
) {
}