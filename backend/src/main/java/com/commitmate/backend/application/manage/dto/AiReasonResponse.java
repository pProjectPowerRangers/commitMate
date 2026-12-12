package com.commitmate.backend.application.manage.dto;

/**
 * GET /api/projects/{projectId}/applicants/{applicationId}/ai-reason 응답.
 * text가 null이면 "AI 설명 없음" (꺼짐·실패·검사 탈락·PENDING 아님). 에러가 아니라 200이다.
 */
public record AiReasonResponse(String text) {

    public static AiReasonResponse of(String text) {
        return new AiReasonResponse(text);
    }

    public static AiReasonResponse none() {
        return new AiReasonResponse(null);
    }
}
