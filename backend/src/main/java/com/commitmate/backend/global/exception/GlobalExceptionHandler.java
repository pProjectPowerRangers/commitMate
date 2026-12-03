package com.commitmate.backend.global.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;


// 에러 안내 창구. 모든 Controller에서 터진 예외를 여기서 받아
// { "code": "...", "message": "..." } 모양의 응답으로 바꾼다.

 //주의: 로그인 확인(Security)에서 나는 401·403은 컨트롤러에 오기 전에 생겨서 여기로 안 온다. (다음 PR에서 처리 예정!

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // 1) 우리가 일부러 던진 예외 (ProjectException, TeamException 등 전부)
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        // e.getMessage(): 기본 메시지 또는 상황에 맞게 바꾼 메시지 (생성자에서 정한 것)
        return toResponse(e.getErrorCode(), e.getMessage());
    }

    // 2) @Valid 검사 실패 (예: @NotBlank인 제목이 비어 있음) → 400
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        FieldError firstError = e.getBindingResult().getFieldError(); // 실패한 칸 중 첫 번째

        String message;
        if (firstError == null) {
            message = CommonErrorCode.INVALID_INPUT.getMessage();
        } else {
            // 예) "title: 비어 있을 수 없습니다"
            message = firstError.getField() + ": " + firstError.getDefaultMessage();
        }
        return toResponse(CommonErrorCode.INVALID_INPUT, message);
    }

    /** 3) 요청 모양 자체가 잘못됨 → 400
     *  - JSON 문법 오류, enum에 없는 값 ("BACKENDD")
     *  - 숫자 자리에 글자 (/api/projects/abc) */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception e) {
        return toResponse(CommonErrorCode.INVALID_INPUT, "요청 형식이 올바르지 않습니다.");
    }

    // 4) 필요한 헤더가 없음 → 400 (지금은 임시 X-User-Id용, JWT가 붙으면 거의 안 쓰임)
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException e) {
        return toResponse(CommonErrorCode.INVALID_INPUT, e.getHeaderName() + " 헤더가 필요합니다.");
    }

    // 5) 없는 주소 → 404 (예: /api/abc)
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NoResourceFoundException e) {
        return toResponse(CommonErrorCode.NOT_FOUND, CommonErrorCode.NOT_FOUND.getMessage());
    }

    // 6) 주소는 맞는데 방식이 틀림 → 405 (예: GET만 있는데 DELETE로 요청)
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e) {
        return toResponse(CommonErrorCode.METHOD_NOT_ALLOWED, CommonErrorCode.METHOD_NOT_ALLOWED.getMessage());
    }

    /** 7) 위에서 못 잡은 나머지 전부 = 우리가 예상 못 한 버그 → 500
     *  IllegalArgumentException도 여기로 온다. (일부러 400으로 안 바꿈: 진짜 버그가 사용자 잘못처럼 숨지 않게)
     *  사용자에겐 내부 정보를 숨기고, 원인은 서버 로그에만 자세히 남긴다. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        log.error("처리하지 못한 예외", e);
        return toResponse(CommonErrorCode.INTERNAL_ERROR, CommonErrorCode.INTERNAL_ERROR.getMessage());
    }

    // 공통: 에러 코드 + 메시지 → 실제 응답(상태 코드 + JSON 본문)으로 만들기
    private ResponseEntity<ErrorResponse> toResponse(ErrorCode errorCode, String message) {
        return ResponseEntity
                .status(errorCode.getStatus())                          // 예) 404
                .body(new ErrorResponse(errorCode.getCode(), message)); // 예) { "code": "PROJECT_001", "message": "..." }
    }
}