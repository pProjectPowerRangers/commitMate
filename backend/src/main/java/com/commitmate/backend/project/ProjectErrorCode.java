package com.commitmate.backend.project;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import com.commitmate.backend.global.exception.ErrorCode;

/**
 * 프로젝트 영역 에러 코드 (상세 설계 2장: 코드 앞부분 PROJECT는 태준 담당).
 * 응답 모양은 { "code": "PROJECT_001", "message": "..." }.
 */
@Getter
@RequiredArgsConstructor
public enum ProjectErrorCode implements ErrorCode{

    PROJECT_NOT_FOUND("PROJECT_001", HttpStatus.NOT_FOUND, "프로젝트를 찾을 수 없습니다."),
    INVALID_FIELD_COUNT("PROJECT_002", HttpStatus.BAD_REQUEST, "분야는 1~3개 선택해야 합니다."),
    END_BEFORE_START("PROJECT_003", HttpStatus.BAD_REQUEST, "종료일은 시작일 이후여야 합니다."),
    START_BEFORE_DEADLINE("PROJECT_004", HttpStatus.BAD_REQUEST, "시작일은 모집 마감일 이후여야 합니다."),
    DUPLICATE_ROLE("PROJECT_005", HttpStatus.BAD_REQUEST, "같은 역할을 두 번 모집할 수 없습니다."),
    DUPLICATE_SKILL("PROJECT_006", HttpStatus.BAD_REQUEST, "같은 기술을 두 번 요구할 수 없습니다."),
    LEADER_ROLE_NOT_RECRUITED("PROJECT_007", HttpStatus.BAD_REQUEST, "팀장 역할은 모집 역할 중 하나여야 합니다."),
    ROLE_FULL("PROJECT_008", HttpStatus.CONFLICT, "이 역할은 정원이 찼습니다."),
    INVALID_REQUIRED_LEVEL("PROJECT_009", HttpStatus.BAD_REQUEST, "요구 레벨은 1~4 사이여야 합니다."),
    /** PR #52 합의: 우대 기술만으로는 등록 불가 (추천 이유·배지가 필수 기술 기준이라서) */
    NO_MANDATORY_SKILL("PROJECT_010", HttpStatus.BAD_REQUEST, "필수 기술을 1개 이상 지정해야 합니다."),
    NOT_RECRUITING("PROJECT_011", HttpStatus.CONFLICT, "모집 중인 프로젝트가 아닙니다.");

    private final String code;
    private final HttpStatus status;
    private final String message;
}
