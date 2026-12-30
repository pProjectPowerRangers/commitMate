package com.commitmate.backend.ai.draft;

import com.commitmate.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** AI 영역 에러 코드. 추천 이유는 실패해도 200(text=null)이라 여기 없다. */
@Getter
@RequiredArgsConstructor
public enum AiErrorCode implements ErrorCode {

    DRAFT_FAILED("AI_001", HttpStatus.SERVICE_UNAVAILABLE, "AI가 초안을 만들지 못했어요. 잠시 후 다시 시도하거나 직접 입력해 주세요."),
    ASSISTANT_FAILED("AI_002", HttpStatus.SERVICE_UNAVAILABLE, "AI가 답을 만들지 못했어요. 잠시 후 다시 물어보거나 아래 지원자 목록을 확인해 주세요.");

    private final String code;
    private final HttpStatus status;
    private final String message;
}
