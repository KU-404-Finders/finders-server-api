package com.finders.app.common.exception;

import com.finders.common.dto.ApiResponse;
import jakarta.validation.ConstraintDefinitionException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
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

    /** multipart {@code request} 파트 누락 등 */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingPart(MissingServletRequestPartException ex) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail("요청 형식이 올바르지 않습니다. form-data에 request(JSON) 파트가 필요합니다."));
    }

    /** JSON 파트 파싱 실패 (Content-Type·형식 오류 등) */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotReadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail("요청 JSON을 읽을 수 없습니다. request 파트의 Content-Type과 JSON 형식을 확인해 주세요."));
    }

    /** Bean Validation 설정 오류 (예: UpdateRequest에 맞는 Validator 없음) */
    @ExceptionHandler(ConstraintDefinitionException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintDefinition(ConstraintDefinitionException ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail("서버 검증 설정 오류입니다. 관리자에게 문의해 주세요."));
    }

    /** DB unique 제약 등 (습득물 수정 시 associatedBuildings 재삽입 타이밍 이슈 등) */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrity(DataIntegrityViolationException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.fail("데이터 충돌이 발생했습니다. 요청을 확인해 주세요."));
    }
}
