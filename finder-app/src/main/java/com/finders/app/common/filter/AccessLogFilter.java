package com.finders.app.common.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AccessLogFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String requestId = extractOrGenerateRequestId(request);
        MDC.put("requestId", requestId);
        response.setHeader("X-Request-Id", requestId);
        long startMs = System.currentTimeMillis();

        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMs = System.currentTimeMillis() - startMs;
            if (log.isInfoEnabled()) {
                log.info(
                        "HTTP {} {} {} {}ms user={}",
                        request.getMethod(),
                        request.getRequestURI(),
                        response.getStatus(),
                        durationMs,
                        resolveUser(request)
                );
            }
            MDC.clear();
        }
    }

    private String extractOrGenerateRequestId(HttpServletRequest request) {
        String fromHeader = request.getHeader("X-Request-Id");
        if (fromHeader != null && !fromHeader.isBlank()) {
            return fromHeader;
        }
        return UUID.randomUUID().toString().substring(0, 8);
    }

    // JWT 인증 후 SecurityContext에 저장된 email을 반환. 비로그인·익명 요청은 anonymous
    private String resolveUser(HttpServletRequest request) {
        Object accessLogUser = request.getAttribute(AccessLogAttributes.AUTHENTICATED_USER);
        if (accessLogUser instanceof String email && !email.isBlank()) {
            return email;
        }

        Authentication authentication = resolveAuthentication(request);

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return "anonymous";
        }
        return authentication.getName();
    }

    private Authentication resolveAuthentication(HttpServletRequest request) {
        Authentication fromHolder = SecurityContextHolder.getContext().getAuthentication();
        if (fromHolder != null
                && fromHolder.isAuthenticated()
                && !(fromHolder instanceof AnonymousAuthenticationToken)) {
            return fromHolder; // ThreadLocal에 남아있으면 사용
        }

        SecurityContext securityContext = (SecurityContext) request.getAttribute(
                RequestAttributeSecurityContextRepository.class.getName() + ".SPRING_SECURITY_CONTEXT"
        );

        if (securityContext == null) {
            return null;
        }

        return securityContext.getAuthentication();
    }

    // Swagger·health check 등 반복 호출 경로는 access log에서 제외 (EC2에서 30초마다 쌓이던 /swagger-ui 노이즈 방지)
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs")
                || path.equals("/swagger-ui.html");
    }
}
