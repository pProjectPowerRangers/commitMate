package com.commitmate.backend.application;

import com.commitmate.backend.global.exception.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * 지원 API 전용 임시 예외 처리. B-1의 ProjectExceptionHandler와 같은 방식, 같은 응답 모양.
 *
 * <p>basePackageClasses로 범위를 이 컨트롤러로 좁혔다.
 * 프로젝트 없음(ProjectException)·팀원 중복(TeamException)은 B-1의 전역 DomainExceptionHandler가 처리한다.
 *
 * <p>TODO(현서 공통 @RestControllerAdvice 머지 후): 이 클래스를 삭제하고 공통 처리로 옮긴다.
 */
// #62의 공통 핸들러에는 모든 예외를 500으로 받는 그물(Exception.class)이 있음.
// 순서를 안 정하면 그쪽이 먼저 잡아서 ApplyException이 500이 될 수 있어서, 이 핸들러를 제일 먼저 검사.
// TODO(#62 머지 후): ApplyException을 BusinessException으로 옮기고 이 클래스는 삭제
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackageClasses = ApplicationController.class)
public class ApplicationExceptionHandler {

    /** e.getMessage()를 쓰는 이유: 동기 오류처럼 상황별 메시지("지금 501자")를 그대로 보여 주려고 */
    @ExceptionHandler(ApplyException.class)
    public ResponseEntity<ErrorResponse> handleApply(ApplyException e) {
        ApplyErrorCode code = e.getErrorCode();
        return ResponseEntity.status(code.getStatus()).body(new ErrorResponse(code.getCode(), e.getMessage()));
    }

    /** 엔티티가 막은 잘못된 상태 전이 (예: 이미 취소한 지원서를 또 취소) → 409 */
    @ExceptionHandler(InvalidApplicationStateException.class)
    public ResponseEntity<ErrorResponse> handleInvalidState(InvalidApplicationStateException e) {
        return toResponse(ApplyErrorCode.APPLICATION_NOT_PENDING);
    }

    /** @Version 충돌. 커밋 시점에 나서 서비스 밖으로 던져진다 → 409 */
    // 이 예외는 서비스 메서드가 끝나고 커밋할 때 남.
    // 그래서 서비스 안에서는 try-catch로 못 잡고, 서비스 밖(컨트롤러를 거쳐 나오는 길)에서 이 핸들러가 받음. 그냥 두면 500이 남.
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOptimisticLock(ObjectOptimisticLockingFailureException e) {
        return toResponse(ApplyErrorCode.CONCURRENT_UPDATE);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .orElse("입력값이 올바르지 않습니다.");
        return badRequest(message);
    }

    /** 그 밖의 잘못된 값. 내부 메시지는 감추고 공통 문구로 응답한다 (동기 오류는 APPLY_011로 따로 나감) */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException e) {
        return badRequest("요청 값이 올바르지 않습니다.");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException e) {
        return badRequest("요청 형식이 올바르지 않습니다.");
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException e) {
        return badRequest(e.getHeaderName() + " 헤더가 필요합니다.");
    }

    private ResponseEntity<ErrorResponse> toResponse(ApplyErrorCode code) {
        return ResponseEntity.status(code.getStatus()).body(new ErrorResponse(code.getCode(), code.getMessage()));
    }

    private ResponseEntity<ErrorResponse> badRequest(String message) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse("COMMON_001", message));
    }
}
