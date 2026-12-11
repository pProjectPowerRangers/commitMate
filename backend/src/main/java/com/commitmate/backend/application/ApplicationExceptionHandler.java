package com.commitmate.backend.application;

import com.commitmate.backend.global.exception.ErrorResponse;
import com.commitmate.backend.project.ProjectController;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 지원 API에서 공통 GlobalExceptionHandler(#62)가 처리하지 못하는 예외 하나만 남긴 핸들러.
 *
 * <p>나머지는 전부 공통 핸들러로 옮겼다.
 * <ul>
 *   <li>ApplyException·InvalidApplicationStateException → BusinessException 상속 → 공통 핸들러가 code·message 그대로 응답</li>
 *   <li>@Valid 실패·JSON 오류 → 공통 핸들러가 400 COMMON_001</li>
 *   <li>IllegalArgumentException → 공통 규칙대로 500 (매칭 계산 안의 안전장치라서, 터지면 사용자 잘못이 아니라 버그)</li>
 * </ul>
 *
 * <p>@Version 충돌(ObjectOptimisticLockingFailureException)은 스프링이 던지는 예외라 BusinessException으로 바꿀 수 없고,
 * 공통 핸들러에 두면 Exception.class 그물에 걸려 500이 된다. 그래서 여기서 409 APPLY_009로 바꾼다.
 * (프론트 queries.ts가 APPLY_008·009를 "화면이 오래됨"으로 보고 새로고침함)
 *
 * <p>@Order(HIGHEST_PRECEDENCE): 순서를 안 정하면 공통 핸들러의 Exception.class가 먼저 잡을 수 있어서 이 핸들러를 먼저 검사.
 * TODO: 공통 핸들러에 낙관적 락 409가 생기면 이 클래스는 삭제.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
// 범위: application 패키지(하위 manage 포함) + project 패키지 (C-6).
// 넓힌 이유: 프로젝트 수정·마감(B-6 ProjectController)도 승인·거절과 겹치면 @Version 충돌이 나서, 빼면 그쪽만 500이 됨.
@RestControllerAdvice(basePackageClasses = {ApplicationController.class, ProjectController.class})
public class ApplicationExceptionHandler {

    /** @Version 충돌. 커밋 시점에 나서 서비스 밖으로 던져진다 → 409 */
    // 이 예외는 서비스 메서드가 끝나고 커밋할 때 남.
    // 그래서 서비스 안에서는 try-catch로 못 잡고, 서비스 밖(컨트롤러를 거쳐 나오는 길)에서 이 핸들러가 받음. 그냥 두면 500이 남.
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOptimisticLock(ObjectOptimisticLockingFailureException e) {
        ApplyErrorCode code = ApplyErrorCode.CONCURRENT_UPDATE;
        return ResponseEntity.status(code.getStatus()).body(new ErrorResponse(code.getCode(), code.getMessage()));
    }
}
