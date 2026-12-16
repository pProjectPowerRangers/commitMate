package com.commitmate.backend.collab.dto;

import com.commitmate.backend.collab.TaskStatus;
import com.commitmate.backend.collab.TeamTask;

import java.time.LocalDate;

/** 할 일 한 개. 담당자 이름은 화면이 팀원 목록(members)에서 찾아 붙인다. 담당자·마감일이 없으면 null */
public record TaskResponse(Long id, String title, Long assigneeId, LocalDate dueDate, TaskStatus status, Long createdBy) {

    public static TaskResponse from(TeamTask task) {
        return new TaskResponse(task.getId(), task.getTitle(), task.getAssigneeId(), task.getDueDate(),
                task.getStatus(), task.getCreatedBy());
    }
}