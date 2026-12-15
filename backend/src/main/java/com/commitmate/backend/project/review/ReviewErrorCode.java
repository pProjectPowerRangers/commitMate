package com.commitmate.backend.project.review;

import com.commitmate.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 협업 온도·팀원 평가 에러 코드 (B-8). 응답 모양은 { "code": "REVIEW_001", "message": "..." }.
 * 프로젝트가 없으면 PROJECT_001(404), 회원이 없으면 USER_003(404)을 그대로 쓴다.
 */
@Getter
@RequiredArgsConstructor
public enum ReviewErrorCode implements ErrorCode {

    /** 완료되지 않았거나, 완료 후 14일이 지남 (상세 설계 5장 엣지 케이스: 409) */
    REVIEW_CLOSED("REVIEW_001", HttpStatus.CONFLICT, "평가할 수 있는 기간이 아닙니다. 프로젝트 완료 후 14일 안에만 평가할 수 있어요."),
    /** 같은 프로젝트에서 같은 팀원을 이미 평가함 (409) */
    ALREADY_REVIEWED("REVIEW_002", HttpStatus.CONFLICT, "이미 평가한 팀원입니다. 평가는 수정하거나 지울 수 없어요."),
    /** 평가하는 사람이 이 프로젝트 팀원이 아님 → 403 (누군지는 아는데 권한이 없음) */
    NOT_TEAM_MEMBER("REVIEW_003", HttpStatus.FORBIDDEN, "이 프로젝트의 팀원만 평가할 수 있습니다."),
    SELF_REVIEW("REVIEW_004", HttpStatus.BAD_REQUEST, "자기 자신은 평가할 수 없습니다."),
    NO_KEYWORD("REVIEW_005", HttpStatus.BAD_REQUEST, "키워드를 1개 이상 골라 주세요."),
    TOO_MANY_KEYWORDS("REVIEW_006", HttpStatus.BAD_REQUEST, "칭찬과 아쉬움은 각각 3개까지 고를 수 있습니다."),
    /** 평가받을 사람이 이 프로젝트 팀원이 아님 */
    REVIEWEE_NOT_MEMBER("REVIEW_007", HttpStatus.BAD_REQUEST, "같은 팀이었던 팀원만 평가할 수 있습니다."),
    /** 함께한 기간이 7일 미만 (가짜 팀으로 온도를 올리는 것 방지) */
    NOT_ENOUGH_TIME_TOGETHER("REVIEW_008", HttpStatus.CONFLICT, "팀에서 7일 이상 함께한 팀원만 평가할 수 있습니다.");

    private final String code;
    private final HttpStatus status;
    private final String message;
}
