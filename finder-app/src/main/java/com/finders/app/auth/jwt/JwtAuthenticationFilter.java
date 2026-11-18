package com.finders.app.auth.jwt;

import com.finders.app.common.filter.AccessLogAttributes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtProvider jwtProvider;
    private final com.finders.domain.user.repository.UserRepository users;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        try {
            // 1. Request Header에서 JWT 토큰 추출
            String jwt = getJwtFromRequest(request);

            boolean withdrawalRequest = "DELETE".equals(request.getMethod())
                    && (request.getContextPath() + "/api/v1/auth/withdraw").equals(request.getRequestURI());
            // 탈퇴 전용 토큰은 정확히 DELETE /auth/withdraw에서만 허용한다.
            if (StringUtils.hasText(jwt)
                    && jwtProvider.validateToken(jwt)
                    && (jwtProvider.isAccessToken(jwt)
                        || (withdrawalRequest && jwtProvider.isWithdrawalToken(jwt)))) {
                // 3. 토큰에서 이메일 추출
                String email = jwtProvider.getEmailFromToken(jwt);

                var user = users.findByEmail(email).orElse(null);
                if (user == null || !user.getId().equals(jwtProvider.getUserIdFromToken(jwt))) {
                    SecurityContextHolder.clearContext();
                    response.setStatus(403);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"success\":false,\"message\":\"유효하지 않은 계정입니다.\"}");
                    return;
                }
                if (user.isSuspended() && !withdrawalRequest) {
                    SecurityContextHolder.clearContext();
                    response.setStatus(403);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"success\":false,\"message\":\"이용이 제한된 계정입니다.\"}");
                    return;
                }

                // Resolve current role from DB so old tokens cannot retain revoked privileges.
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(email, null, java.util.List.of(
                                new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + user.getRole().name())));

                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                // 5. SecurityContext에 인증 정보 저장 -> 이제 컨트롤러에서 이 유저가 누군지 알 수 있습니다
                SecurityContextHolder.getContext().setAuthentication(authentication);
                request.setAttribute(AccessLogAttributes.AUTHENTICATED_USER, email);
                request.setAttribute("authenticatedUserId", user.getId());
            }
        } catch (Exception ex) {
            SecurityContextHolder.clearContext();
            // 토큰 검증 실패 시 로그만 남기고 다음 필터로 넘깁니다. (인증되지 않은 상태로 처리됨)
            logger.error("Security Context에 인증 정보를 설정할 수 없습니다.", ex);
        }

        // 6. 다음 필터(혹은 컨트롤러)로 요청을 넘김
        filterChain.doFilter(request, response);
    }

    private String getJwtFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7); // "Bearer " 이후의 문자열 반환
        }
        return null;
    }
}
