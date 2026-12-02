package com.commitmate.backend.global.exception;

import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectException;
import com.commitmate.backend.team.TeamErrorCode;
import com.commitmate.backend.team.TeamException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 프로젝트·팀 도메인 예외를 { code, message }로 바꾼다. 모든 컨트롤러에 적용된다.
 *
 * <p>범위를 project 패키지로 좁히지 않은 이유: C-3 승인 API(application 패키지)에서
 * ProjectRole.increaseFilled()의 ROLE_FULL이나 Team.addMember()의 ALREADY_MEMBER가 나와도
 * 500이 아니라 409로 내려가야 해서. 이 두 예외만 처리하므로 다른 모듈 예외 처리와 겹치지 않는다.
 *
 * <p>TODO(현서 공통 @RestControllerAdvice 머지 후): 공통 BusinessException 처리로 합치고 이 클래스는 삭제
 */
@RestControllerAdvice
public class DomainExceptionHandler {

    @ExceptionHandler(ProjectException.class)
    public ResponseEntity<ErrorResponse> handleProject(ProjectException e) {
        ProjectErrorCode code = e.getErrorCode();
        return ResponseEntity.status(code.getStatus()).body(new ErrorResponse(code.getCode(), code.getMessage()));
    }

    @ExceptionHandler(TeamException.class)
    public ResponseEntity<ErrorResponse> handleTeam(TeamException e) {
        TeamErrorCode code = e.getErrorCode();
        return ResponseEntity.status(code.getStatus()).body(new ErrorResponse(code.getCode(), code.getMessage()));
    }
}
