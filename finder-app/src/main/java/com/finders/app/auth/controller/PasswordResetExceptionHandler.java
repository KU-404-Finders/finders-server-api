package com.finders.app.auth.controller;

import com.finders.common.dto.ApiResponse;
import com.finders.common.exception.PasswordResetRateLimitException;
import com.finders.common.exception.PasswordResetUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/** 인증값이 들어갈 수 있는 원본 예외/바인딩 결과를 기존 디버그 응답·로그로 보내지 않는다. */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = PasswordResetController.class)
public class PasswordResetExceptionHandler {
    @ExceptionHandler(PasswordResetRateLimitException.class)
    public ResponseEntity<ApiResponse<Void>> limited(PasswordResetRateLimitException exception) {
        return ResponseEntity.status(429).cacheControl(CacheControl.noStore())
                .header("Retry-After", Long.toString(exception.getRetryAfterSeconds()))
                .body(ApiResponse.fail(exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> invalidFields(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                errors.put(error.getField(), error.getDefaultMessage()));
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail("입력 값을 확인해 주세요.", errors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> invalidJson() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail("요청 JSON 형식이 올바르지 않습니다."));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> unsupportedMediaType() {
        return ResponseEntity.status(415).cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail("Content-Type은 application/json이어야 합니다."));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> unsupportedMethod() {
        return ResponseEntity.status(405).cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail("지원하지 않는 HTTP 메서드입니다."));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> invalid(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail(exception.getMessage()));
    }

    @ExceptionHandler(PasswordResetUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> unavailable(PasswordResetUnavailableException exception) {
        log.error("비밀번호 재설정 인프라 처리 실패");
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail(exception.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> failed(Exception exception) {
        log.error("비밀번호 재설정 처리 실패 type={}", exception.getClass().getSimpleName());
        return ResponseEntity.internalServerError().cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail("비밀번호 재설정에 실패했습니다. 처음부터 다시 진행해 주세요."));
    }
}
