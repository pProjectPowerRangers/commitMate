package com.commitmate.backend.project;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 프로젝트 API 전용 임시 예외 처리. 공통 에러 형식 { "code", "message" }를 따른다.
 *
 * <p>TODO(현서 공통 @RestControllerAdvice 머지 후): 이 클래스와 ErrorResponse를 삭제하고 공통 처리로 옮긴다.
 * basePackageClasses로 범위를 project 패키지로 좁혀서, 공통 처리와 동시에 있어도 다른 모듈에 영향이 없다.
 */
@RestControllerAdvice(basePackageClasses = ProjectController.class)
public class ProjectExceptionHandler {

    public record ErrorResponse(String code, String message) {
    }

    @ExceptionHandler(ProjectException.class)
    public ResponseEntity<ErrorResponse> handleProject(ProjectException e) {
        ProjectErrorCode code = e.getErrorCode();
        return ResponseEntity.status(code.getStatus()).body(new ErrorResponse(code.getCode(), code.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .orElse("입력값이 올바르지 않습니다.");
        return badRequest(message);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, IllegalArgumentException.class})
    public ResponseEntity<ErrorResponse> handleBadInput(Exception e) {
        return badRequest("요청 형식이 올바르지 않습니다.");
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException e) {
        return badRequest(e.getHeaderName() + " 헤더가 필요합니다.");
    }

    private ResponseEntity<ErrorResponse> badRequest(String message) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse("COMMON_001", message));
    }
}
