package com.finders.app.common.exception;

import com.finders.common.dto.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;

/** 컨트롤러 예외를 {@link ApiResponse} JSON으로 변환한다. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** {@Valid} 실패: 필드 오류 맵을 {errors}에 담는다. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error ->
                errors.put(error.getField(), error.getDefaultMessage())
        );
        return ResponseEntity.badRequest()
                .body(ApiResponse.<Void>fail("입력 값을 확인해 주세요.", errors));
    }

    /** {ResponseStatusException}: 404 등 HTTP 상태와 메시지를 그대로 반환한다. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatus(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : "요청을 처리할 수 없습니다.";
        return ResponseEntity.status(ex.getStatusCode())
                .body(ApiResponse.fail(message));
    }

    /** {@code IllegalArgumentException}, {@code IllegalStateException} 등 비즈니스 예외. */
    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<ApiResponse<Void>> handleBusinessExceptions(RuntimeException ex) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.<Void>fail(ex.getMessage()));
    }
}
