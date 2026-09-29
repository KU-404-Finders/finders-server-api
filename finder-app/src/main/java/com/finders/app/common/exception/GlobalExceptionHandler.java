package com.finders.app.common.exception;

import com.finders.common.exception.EmailDeliveryException;
import com.finders.common.exception.RedisOperationException;
import com.finders.common.dto.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintDefinitionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;

/**
 * 컨트롤러 예외를 {@link ApiResponse} JSON으로 변환한다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(org.springframework.security.access.AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.fail("접근 권한이 없습니다."));
    }

    /**
     * {@Valid} 실패: 필드 오류 맵을 {errors}에 담는다.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error ->
                errors.put(error.getField(), error.getDefaultMessage())
        );
        logClientError(ex, HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.badRequest()
                .body(ApiResponse.<Void>fail("입력 값을 확인해 주세요.", errors));
    }

    /**
     * {ResponseStatusException}: 404 등 HTTP 상태와 메시지를 그대로 반환한다.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatus(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : "요청을 처리할 수 없습니다.";
        int status = ex.getStatusCode().value();
        logClientError(ex, status);
        return ResponseEntity.status(ex.getStatusCode())
                .body(ApiResponse.fail(message));
    }

    /**
     * {@code IllegalArgumentException}, {@code IllegalStateException} 등 비즈니스 예외.
     */
    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<ApiResponse<Void>> handleBusinessExceptions(RuntimeException ex) {
        logClientError(ex, HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.badRequest()
                .body(ApiResponse.<Void>fail(ex.getMessage()));
    }

    /**
     * 경로·쿼리 파라미터 타입 오류 (예: 숫자 ID 대신 문자열 입력).
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        logClientError(ex, HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail("요청 파라미터 형식이 올바르지 않습니다.",
                        Map.of(ex.getName(), "올바른 형식의 값을 입력해 주세요.")));
    }

    /**
     * multipart {@code request} 파트 누락 등
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingPart(MissingServletRequestPartException ex) {
        logClientError(ex, HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail("요청 형식이 올바르지 않습니다. form-data에 request(JSON) 파트가 필요합니다."));
    }

    /**
     * multipart 본문 파싱 실패 (boundary 누락, Content-Type만 지정, 손상된 form-data 등).
     * 클라이언트 요청 형식 오류이므로 500이 아닌 400으로 응답한다.
     */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMultipart(MultipartException ex) {
        logClientError(ex, HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(
                        "multipart/form-data 요청 형식이 올바르지 않습니다. "
                                + "request(JSON) 파트와 image(파일) 파트를 boundary가 포함된 form-data로 전송해 주세요. "
                                + "Content-Type 헤더에 boundary를 직접 넣지 말고, 클라이언트(OkHttp·curl -F)가 생성하도록 하세요. "
                                + "[원인타입: " + ex.getClass().getSimpleName() + "] "
                                + "[원인메시지: " + safeMessage(ex) + "]"
                ));
    }

    /**
     * multipart 파일 크기 초과 (spring.servlet.multipart.max-file-size)
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        logClientError(ex, HttpStatus.PAYLOAD_TOO_LARGE.value());
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(ApiResponse.fail(
                        "이미지 크기가 서버 업로드 한도를 초과했습니다. 10MB 이하 이미지를 사용해 주세요. " +
                                "[원인타입: " + ex.getClass().getSimpleName() + "] " +
                                "[원인메시지: " + safeMessage(ex) + "]"
                ));
    }

    /**
     * JSON 파트 파싱 실패 (Content-Type·형식 오류 등)
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotReadable(HttpMessageNotReadableException ex) {
        logClientError(ex, HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail("요청 JSON을 읽을 수 없습니다. request 파트의 Content-Type과 JSON 형식을 확인해 주세요."));
    }

    /**
     * Bean Validation 설정 오류 (예: UpdateRequest에 맞는 Validator 없음)
     */
    @ExceptionHandler(ConstraintDefinitionException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintDefinition(ConstraintDefinitionException ex) {
        log.error("Bean Validation 설정 예외", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail("서버 검증 설정 오류입니다. 관리자에게 문의해 주세요."));
    }

    /**
     * DB unique 제약 등 (습득물 수정 시 associatedBuildings 재삽입 타이밍 이슈 등)
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrity(DataIntegrityViolationException ex) {
        logClientError(ex, HttpStatus.CONFLICT.value());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.fail("데이터 충돌이 발생했습니다. 요청을 확인해 주세요."));
    }

    /**
     * 메일 인프라(SMTP, MimeMessage 생성) 장애.
     * 사용자 재시도로 해결되지 않는 경우가 많으므로 503으로 내려 서버/인프라 문제를 명확히 알린다.
     */
    @ExceptionHandler(EmailDeliveryException.class)
    public ResponseEntity<ApiResponse<Void>> handleEmailDelivery(EmailDeliveryException ex) {
        log.error("이메일 발송 예외", ex);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.fail(ex.getMessage()));
    }

    /**
     * Redis 저장/조회 장애.
     * 인증 흐름의 핵심 의존성 장애이므로 503으로 매핑한다.
     */
    @ExceptionHandler(RedisOperationException.class)
    public ResponseEntity<ApiResponse<Void>> handleRedisOperation(RedisOperationException ex) {
        log.error("Redis 연산 예외", ex);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.fail(ex.getMessage()));
    }

    /**
     * 미처리 예외에 대한 최종 안전망.
     * 디버깅을 위해 원인 타입과 메시지를 함께 응답에 포함한다.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnhandled(Exception ex) {
        log.error("미처리 예외", ex);
        Throwable rootCause = ex.getCause() != null ? ex.getCause() : ex;
        String rootType = rootCause.getClass().getSimpleName();
        String rootMessage = rootCause.getMessage() == null || rootCause.getMessage().isBlank()
                ? "메시지 없음"
                : rootCause.getMessage();

        String debugMessage = "요청 처리 중 서버 내부 오류가 발생했습니다. " +
                "[예외타입: " + ex.getClass().getSimpleName() + "] " +
                "[원인타입: " + rootType + "] " +
                "[원인메시지: " + rootMessage + "]";

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail(debugMessage));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        logClientError(ex, HttpStatus.METHOD_NOT_ALLOWED.value());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiResponse.fail("지원하지 않는 HTTP 메서드입니다."));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        logClientError(ex, HttpStatus.UNSUPPORTED_MEDIA_TYPE.value());
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(ApiResponse.fail("지원하지 않는 Content-Type입니다. API 문서를 확인해 주세요."));
    }

    private static String safeMessage(Throwable throwable) {
        return throwable.getMessage() == null || throwable.getMessage().isBlank()
                ? "메시지 없음"
                : throwable.getMessage();
    }

    // 4xx 등 클라이언트/요청 오류를 한 줄로 남김
    private void logClientError(Exception ex, int status) {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            log.warn(
                    "API client error status={} type={} msg={}",
                    status,
                    ex.getClass().getSimpleName(),
                    safeMessage(ex)
            );
            return;
        }

        log.warn(
                "API client error {} {} status={} type={} msg={}",
                request.getMethod(),
                request.getRequestURI(),
                status,
                ex.getClass().getSimpleName(),
                safeMessage(ex)
        );
    }

    private HttpServletRequest currentRequest() {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletRequestAttributes) {
            return servletRequestAttributes.getRequest();
        }
        return null;
    }
}
