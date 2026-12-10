package com.commitmate.backend.application;

import com.commitmate.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 지원 영역 에러 코드 (접두어 APPLY, #57 리뷰에서 현서와 맞춤). 응답 모양은 B-1과 같은 { "code": "APPLY_001", "message": "..." }.
 *
 * <p>상태 코드 고르는 기준
 * <ul>
 *   <li>400: 요청 자체가 말이 안 됨 (내 프로젝트에 지원, 모집하지 않는 역할)</li>
 *   <li>403: 남의 지원서를 건드림</li>
 *   <li>409: 요청은 맞는데 "지금 서버 상태"와 부딪힘 (이미 지원함, 마감됨, 이미 처리된 지원서)</li>
 * </ul>
 */
@Getter
@RequiredArgsConstructor
public enum ApplyErrorCode implements ErrorCode {       // A가 만든 인터페이스

    APPLICATION_NOT_FOUND("APPLY_001", HttpStatus.NOT_FOUND, "지원서를 찾을 수 없습니다."),
    OWN_PROJECT("APPLY_002", HttpStatus.BAD_REQUEST, "내 프로젝트에는 지원할 수 없습니다."),
    PROJECT_NOT_RECRUITING("APPLY_003", HttpStatus.CONFLICT, "모집이 마감된 프로젝트입니다."),
    ROLE_NOT_RECRUITED("APPLY_004", HttpStatus.BAD_REQUEST, "이 프로젝트가 모집하지 않는 역할입니다."),
    ALREADY_APPLIED("APPLY_005", HttpStatus.CONFLICT, "이미 지원한 프로젝트입니다."),
    REJECTED_BEFORE("APPLY_006", HttpStatus.CONFLICT, "거절된 프로젝트에는 다시 지원할 수 없습니다."),
    NOT_APPLICANT("APPLY_007", HttpStatus.FORBIDDEN, "본인의 지원서만 취소할 수 있습니다."),
    /** 엔티티의 InvalidApplicationStateException을 이 코드로 바꿔 응답한다 */
    APPLICATION_NOT_PENDING("APPLY_008", HttpStatus.CONFLICT, "이미 처리된 지원서입니다."),
    /** @Version 충돌: 승인과 취소가 동시에 들어와 한쪽이 늦은 경우 */
    CONCURRENT_UPDATE("APPLY_009", HttpStatus.CONFLICT, "다른 요청이 먼저 처리되었습니다. 새로고침 후 다시 시도해 주세요."),
    /** 엔티티 안전장치: 다른 프로젝트의 역할로 지원서를 만들려고 함 (#57 리뷰 47번 줄) */
    ROLE_NOT_IN_PROJECT("APPLY_010", HttpStatus.BAD_REQUEST, "이 프로젝트의 역할이 아닙니다."),
    /** 동기 비었음·500자 초과. 실제 응답 메시지는 엔티티가 상황에 맞게 바꿔 넣는다 */
    INVALID_MOTIVATION("APPLY_011", HttpStatus.BAD_REQUEST, "지원 동기를 확인해 주세요."),
    /** C-2 완료 기준 "기술 0개 400": 보유 기술이 없으면 매칭 점수를 계산할 수 없다 */
    NO_SKILLS("APPLY_012", HttpStatus.BAD_REQUEST, "보유 기술을 1개 이상 등록해야 지원할 수 있습니다."),
    /** 로그인한 사용자(토큰의 회원 번호)가 DB에 없음 (탈퇴 등) */
    APPLICANT_NOT_FOUND("APPLY_013", HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."),
    /** C-3: 팀장이 아닌 사람이 승인·거절하려 함 <br>
     * "남의 것을 건드림 = 403". 401은 "누군지 모름(로그인 안 함)"이고, 403은 "누군지는 아는데 권한이 없음". <br>
     * C-4: 지원자 목록·상세·팀 밸런스 조회에서도 같은 코드를 쓴다. 기본 메시지가 "승인·거절"이라
     * 조회 때는 메시지만 바꿔서 던진다 (예: "팀장만 지원자 목록을 볼 수 있습니다.").
     * 코드는 하나라서 프론트는 APPLY_014만 보고 "팀장 전용" 처리를 하면 된다.
     */
    NOT_LEADER("APPLY_014", HttpStatus.FORBIDDEN, "팀장만 지원서를 승인·거절할 수 있습니다."),
    /** C-4: 지원자 목록 ?sort= 값이 contribution·match·date 중 하나가 아님 */
    INVALID_SORT("APPLY_015", HttpStatus.BAD_REQUEST, "정렬은 contribution, match, date 중 하나여야 합니다."),
    /** C-4: 지원자 목록 ?status= 값이 PENDING·APPROVED·REJECTED 중 하나가 아님 (취소된 지원서는 팀장에게 안 보여 줌) */
    INVALID_STATUS("APPLY_016", HttpStatus.BAD_REQUEST, "상태는 PENDING, APPROVED, REJECTED 중 하나여야 합니다.");

    private final String code;          // 프론트가 구분할 때 쓰는 값 "APPLY_005"
    private final HttpStatus status;    // 409, 400 같은 HTTP 상태
    private final String message;       // 사용자에게 보여 줄 문장
}
