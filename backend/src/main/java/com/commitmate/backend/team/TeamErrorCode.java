package com.commitmate.backend.team;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import com.commitmate.backend.global.exception.ErrorCode;

/**
 * 팀 영역 에러 코드. 응답 모양은 { "code": "TEAM_001", "message": "..." }.
 */
@Getter
@RequiredArgsConstructor
public enum TeamErrorCode implements ErrorCode {

    ALREADY_MEMBER("TEAM_001", HttpStatus.CONFLICT, "이미 이 팀의 팀원입니다.");

    private final String code;
    private final HttpStatus status;
    private final String message;
}
