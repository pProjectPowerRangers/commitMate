package com.commitmate.backend.collab.dto;

import com.commitmate.backend.collab.TaskStatus;
import jakarta.validation.constraints.NotNull;

/** 할 일 상태 바꾸기. TODO / IN_PROGRESS / DONE 말고 다른 값이면 400 COMMON_001 */
public record TaskStatusRequest(@NotNull TaskStatus status) {
}