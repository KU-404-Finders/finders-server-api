package com.finders.app.auth.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;

@Component
public class JwtProvider {

    private static final String TOKEN_TYPE_CLAIM = "token_type";
    private static final String ACCESS_TOKEN_TYPE = "ACCESS";
    private static final String REFRESH_TOKEN_TYPE = "REFRESH";

    private final SecretKey secretKey;
    private final long accessTokenValidityInMilliseconds;
    private final long refreshTokenValidityInMilliseconds;

    public JwtProvider(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.access-token-validity-in-seconds}") long accessTokenValidityInSeconds,
            @Value("${jwt.refresh-token-validity-in-seconds}") long refreshTokenValidityInSeconds) {

        // 문자열 Secret을 JJWT 라이브러리가 사용할 수 있는 암호화 키 객체로 변환합니다.
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes());
        this.accessTokenValidityInMilliseconds = accessTokenValidityInSeconds * 1000;
        this.refreshTokenValidityInMilliseconds = refreshTokenValidityInSeconds * 1000;
    }

    /**
     * Access Token 생성
     */
    public String createAccessToken(String email, Long userId) {
        return createToken(email, userId, accessTokenValidityInMilliseconds, ACCESS_TOKEN_TYPE);
    }

    /**
     * Refresh Token 생성
     */
    public String createRefreshToken(String email, Long userId) {
        return createToken(email, userId, refreshTokenValidityInMilliseconds, REFRESH_TOKEN_TYPE);
    }

    public String createWithdrawalToken(String email, Long userId) {
        return createToken(email, userId, 5 * 60 * 1000L, "WITHDRAWAL");
    }

    public boolean isWithdrawalToken(String token) {
        return hasTokenType(token, "WITHDRAWAL");
    }

    public Long getUserIdFromToken(String token) {
        Number id = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token)
                .getPayload().get("user_id", Number.class);
        return id == null ? null : id.longValue();
    }

    // 공통 토큰 생성 로직
    private String createToken(String email, Long userId, long validityInMilliseconds, String tokenType) {
        Date now = new Date();
        Date validity = new Date(now.getTime() + validityInMilliseconds);

        return Jwts.builder()
                .subject(email)
                .claim("user_id", java.util.Objects.requireNonNull(userId))
                .id(java.util.UUID.randomUUID().toString())
                .claim(TOKEN_TYPE_CLAIM, tokenType)
                .issuedAt(now)  // 발행 시간
                .expiration(validity) // 만료 시간
                .signWith(secretKey) // 위조 방지를 위해 Secret Key로 서명
                .compact(); // 토큰을 문자열로 압축(직렬화)
    }

    /**
     * 토큰에서 이메일(Subject) 추출
     */
    public String getEmailFromToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        return claims.getSubject();
    }

    public boolean isAccessToken(String token) {
        return hasTokenType(token, ACCESS_TOKEN_TYPE);
    }

    public boolean isRefreshToken(String token) {
        return hasTokenType(token, REFRESH_TOKEN_TYPE);
    }

    private boolean hasTokenType(String token, String expectedTokenType) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return expectedTokenType.equals(claims.get(TOKEN_TYPE_CLAIM, String.class));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 토큰 유효성 및 만료 여부 검증
     */
    public boolean validateToken(String token) {
        try {
            Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token);
            return true;
        } catch (Exception e) {
            // 토큰이 위조되었거나 만료된 경우
            // (실무에서는 ExpiredJwtException, SignatureException 등을 구분해서 로깅합니다)
            return false;
        }
    }
}