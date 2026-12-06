package com.commitmate.backend.global.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

// 에러 안내 창구. 모든 Controller에서 터진 예외를 여기서 받아
// { "code": "...", "message": "..." } 모양의 응답으로 바꾼다.
//
// ResponseEntityExceptionHandler(부모)를 상속하는 이유:
//   스프링 요청 예외(필수 파라미터 없음, JSON 아님, 없는 주소, 방식 틀림 등 약 20종)를
//   부모가 이미 알맞은 상태 코드(400·404·405·415...)로 처리해 준다.
//   우리는 응답 "모양"만 바꾸면 된다 → 아래 handleExceptionInternal 하나만 덮어쓴다.
//
// 주의 1: 부모가 처리하는 예외(MethodArgumentNotValidException 등)에 @ExceptionHandler를 또 달면
//        "같은 예외를 두 군데서 처리" 에러로 서버가 안 뜬다.
// 주의 2: 로그인 확인(Security)에서 나는 401·403은 컨트롤러에 오기 전에 생겨서 여기로 안 온다. (다음 PR에서 처리)

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // 1) 우리가 일부러 던진 예외 (ProjectException, TeamException 등 전부)
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        // e.getMessage(): 기본 메시지 또는 상황에 맞게 바꾼 메시지 (생성자에서 정한 것)
        return toResponse(e.getErrorCode(), e.getMessage());
    }

    // 2) 스프링 요청 예외 전부 → 부모가 상태 코드를 정한 뒤 이 메서드를 부른다. 여기서 { code, message }로 바꾼다.
    //    (부모의 메서드를 덮어쓰는 거라 이름·매개변수·반환 타입(ResponseEntity<Object>)을 부모와 똑같이 써야 한다)
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {

        ErrorCode errorCode = toCommonErrorCode(statusCode);

        // 5xx는 스프링 내부 문제(응답 변환 실패 등) → 우리가 봐야 하니 로그를 남긴다
        if (statusCode.is5xxServerError()) {
            log.error("스프링 요청 처리 중 서버 오류", ex);
        }

        ErrorResponse errorBody = new ErrorResponse(errorCode.getCode(), toMessage(ex, errorCode));
        return ResponseEntity
                .status(statusCode) // 부모가 정한 상태 코드 그대로 (400, 405, 415 ...)
                .headers(headers)   // 부모가 붙인 헤더 유지 (예: 405일 때 "Allow: GET" 헤더)
                .body(errorBody);
    }

    /** 7) 위에서 못 잡은 나머지 전부 = 우리가 예상 못 한 버그 → 500
     * IllegalArgumentException도 여기로 온다. (일부러 400으로 안 바꿈: 진짜 버그가 사용자 잘못처럼 숨지 않게)
     * 사용자에겐 내부 정보를 숨기고, 원인은 서버 로그에만 자세히 남긴다. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        log.error("처리하지 못한 예외", e);
        return toResponse(CommonErrorCode.INTERNAL_ERROR, CommonErrorCode.INTERNAL_ERROR.getMessage());
    }

    // ───────── 아래는 도우미 메서드 ─────────

    // 상태 코드 → 우리 에러 코드
    private ErrorCode toCommonErrorCode(HttpStatusCode statusCode) {
        int status = statusCode.value();
        if (status == 404) {
            return CommonErrorCode.NOT_FOUND;              // 없는 주소
        }
        if (status == 405) {
            return CommonErrorCode.METHOD_NOT_ALLOWED;     // GET만 되는데 DELETE로 보냄
        }
        if (status == 415) {
            return CommonErrorCode.UNSUPPORTED_MEDIA_TYPE; // JSON이 아닌 형식
        }
        if (statusCode.is5xxServerError()) {
            return CommonErrorCode.INTERNAL_ERROR;
        }
        return CommonErrorCode.INVALID_INPUT;              // 그 밖의 4xx는 전부 "입력값이 올바르지 않음"
    }

    // 예외 종류별로 사용자가 알아듣기 쉬운 메시지 만들기
    // (ex instanceof A a) = "ex가 A 종류라면, A 모양으로 꺼내서 a라고 부르자"
    private String toMessage(Exception ex, ErrorCode errorCode) {
        // @Valid 요청 본문 검사 실패 → "title: 제목을 입력해 주세요"
        if (ex instanceof MethodArgumentNotValidException e) {
            FieldError firstError = e.getBindingResult().getFieldError();
            if (firstError != null) {
                return firstError.getField() + ": " + firstError.getDefaultMessage();
            }
        }
        // @RequestParam·@PathVariable에 붙인 @Min 같은 검사 실패 → 첫 번째 실패 메시지
        if (ex instanceof HandlerMethodValidationException e && !e.getAllErrors().isEmpty()) {
            return e.getAllErrors().get(0).getDefaultMessage();
        }
        // 필수 헤더 없음 (임시 X-User-Id)
        if (ex instanceof MissingRequestHeaderException e) {
            return e.getHeaderName() + " 헤더가 필요합니다.";
        }
        // 필수 ?파라미터 없음 (예: ?keyword= 빠짐)
        if (ex instanceof MissingServletRequestParameterException e) {
            return e.getParameterName() + " 값이 필요합니다.";
        }
        // JSON 문법 오류, enum에 없는 값, 숫자 자리에 글자 등
        if (errorCode == CommonErrorCode.INVALID_INPUT) {
            return "요청 형식이 올바르지 않습니다.";
        }
        return errorCode.getMessage(); // 404·405·415·500은 에러 코드의 기본 메시지
    }

    // 에러 코드 + 메시지 → 실제 응답(상태 코드 + JSON 본문)
    private ResponseEntity<ErrorResponse> toResponse(ErrorCode errorCode, String message) {
        return ResponseEntity
                .status(errorCode.getStatus())                          // 예) 404
                .body(new ErrorResponse(errorCode.getCode(), message)); // 예) { "code": "PROJECT_001", "message": "..." }
    }
}