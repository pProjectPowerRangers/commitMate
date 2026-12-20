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
    NOT_RECRUITING("PROJECT_011", HttpStatus.CONFLICT, "모집 중인 프로젝트가 아닙니다."),
    /** B-6: 수정·삭제·상태 변경은 팀장만. "누군지는 아는데 권한이 없음" → 403 (APPLY_014와 같은 기준) */
    NOT_LEADER("PROJECT_012", HttpStatus.FORBIDDEN, "팀장만 프로젝트를 수정·삭제할 수 있습니다."),
    /** B-6: 팀장 말고 팀원이 한 명이라도 있으면 삭제 불가 */
    HAS_MEMBERS("PROJECT_013", HttpStatus.CONFLICT, "팀원이 있는 프로젝트는 삭제할 수 없습니다."),
    /** B-6: 상태 순서(RECRUITING → CLOSED → IN_PROGRESS → COMPLETED)를 건너뛰거나 되돌리려 함 */
    INVALID_STATUS_TRANSITION("PROJECT_014", HttpStatus.CONFLICT, "지금 상태에서는 이 상태로 바꿀 수 없습니다."),
    /** B-6: 이미 채워진 자리보다 정원을 적게 줄이려 함 */
    CAPACITY_BELOW_FILLED("PROJECT_015", HttpStatus.CONFLICT, "모집 인원을 현재 충원 수보다 적게 줄일 수 없습니다."),
    /** B-6: 충원된 사람(팀장 포함)이나 지원서가 있는 역할을 지우려 함. 지원서가 이 역할을 가리키고 있어서 지우면 FK가 깨진다 */
    ROLE_IN_USE("PROJECT_016", HttpStatus.CONFLICT, "팀원이나 지원서가 있는 역할은 삭제할 수 없습니다."),
    /** B-1(#55) 후속: 등록·수정 요청의 요구 기술에 없는 기술 번호가 있음 (프로필의 USER_004와 같은 기준) */
    SKILL_NOT_FOUND("PROJECT_017", HttpStatus.BAD_REQUEST, "존재하지 않는 기술입니다."),
    /** 지원 전 질문(사용자 테스트 반영): 이 공고에 없는 질문 번호 */
    QUESTION_NOT_FOUND("PROJECT_018", HttpStatus.NOT_FOUND, "질문을 찾을 수 없습니다."),
    /** 지원 전 질문: 답은 팀장만 (NOT_LEADER와 같은 403 기준, 메시지만 다름) */
    NOT_LEADER_TO_ANSWER("PROJECT_019", HttpStatus.FORBIDDEN, "팀장만 질문에 답할 수 있습니다.");

    private final String code;
    private final HttpStatus status;
    private final String message;
}
