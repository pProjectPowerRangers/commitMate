package com.commitmate.backend.collab;

import com.commitmate.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 협업 공간 에러 코드. 응답 모양은 { "code": "COLLAB_001", "message": "..." }.
 */
@Getter
@RequiredArgsConstructor
public enum CollabErrorCode implements ErrorCode {

    NOT_TEAM_MEMBER("COLLAB_001", HttpStatus.FORBIDDEN, "이 팀의 팀원만 협업 공간에 들어올 수 있습니다."),
    LEADER_ONLY("COLLAB_002", HttpStatus.FORBIDDEN, "모임 시간은 팀장만 정할 수 있습니다."),
    LINK_NOT_FOUND("COLLAB_003", HttpStatus.NOT_FOUND, "링크를 찾을 수 없습니다."),
    INVALID_SLOTS("COLLAB_004", HttpStatus.BAD_REQUEST, "가능 시간 형식이 올바르지 않습니다."),
    INVALID_MEETING("COLLAB_005", HttpStatus.BAD_REQUEST, "모임 시간이 올바르지 않습니다."),
    INVALID_LINK("COLLAB_006", HttpStatus.BAD_REQUEST, "링크 주소는 http:// 또는 https://로 시작해야 합니다."),
    TOO_MANY_LINKS("COLLAB_007", HttpStatus.CONFLICT, "링크는 팀마다 30개까지 추가할 수 있습니다."),
    STAGE_LEADER_ONLY("COLLAB_008", HttpStatus.FORBIDDEN, "진행 단계는 팀장만 바꿀 수 있습니다."),
    INVALID_PROGRESS("COLLAB_009", HttpStatus.BAD_REQUEST, "진행 단계는 2~10개, 이름은 1~20자로 정해 주세요."),
    TASK_NOT_FOUND("COLLAB_010", HttpStatus.NOT_FOUND, "할 일을 찾을 수 없습니다."),
    INVALID_ASSIGNEE("COLLAB_011", HttpStatus.BAD_REQUEST, "담당자는 이 팀의 팀원 중에서 골라 주세요."),
    TOO_MANY_TASKS("COLLAB_012", HttpStatus.CONFLICT, "할 일은 팀마다 100개까지 만들 수 있습니다."),
    // 낙관적 락: 화면을 연 뒤 다른 팀원이 먼저 고쳤다 → 덮어쓰지 않고 409. 프론트는 새로 불러와 보여 준다
    TASK_CONFLICT("COLLAB_013", HttpStatus.CONFLICT, "다른 팀원이 먼저 이 할 일을 바꿨어요. 새로 불러온 내용을 확인하고 다시 시도해 주세요."),
    INVALID_MEETING_DATE("COLLAB_014", HttpStatus.BAD_REQUEST, "고를 수 없는 모임 날짜예요. 이미 지났거나 프로젝트 기간을 벗어났어요."),
    MEETING_NOT_FOUND("COLLAB_015", HttpStatus.NOT_FOUND, "모임을 찾을 수 없습니다."),
    MEETING_OVERLAP("COLLAB_016", HttpStatus.CONFLICT, "이미 정한 모임과 시간이 겹쳐요."),
    TOO_MANY_MEETINGS("COLLAB_017", HttpStatus.CONFLICT, "모임은 팀마다 10개까지 정할 수 있습니다."),
    LINK_CATEGORY_NOT_FOUND("COLLAB_018", HttpStatus.NOT_FOUND, "링크 카테고리를 찾을 수 없습니다."),
    DUPLICATE_LINK_CATEGORY("COLLAB_019", HttpStatus.CONFLICT, "이미 있는 카테고리 이름이에요."),
    TOO_MANY_LINK_CATEGORIES("COLLAB_020", HttpStatus.CONFLICT, "링크 카테고리는 팀마다 10개까지 만들 수 있습니다.");

    private final String code;
    private final HttpStatus status;
    private final String message;
}