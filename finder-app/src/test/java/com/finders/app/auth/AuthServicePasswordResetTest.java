package com.finders.app.auth;

import com.finders.app.auth.jwt.JwtProvider;
import com.finders.app.auth.service.AuthService;
import com.finders.common.dto.LoginRequest;
import com.finders.common.dto.ReissueRequest;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.domain.UserRole;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.redis.service.RedisService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthServicePasswordResetTest {
    private final UserRepository users = mock(UserRepository.class);
    private final RedisService redis = mock(RedisService.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final JwtProvider jwt = new JwtProvider("test-only-secret-with-at-least-thirty-two-bytes", 3600, 7200);
    private final AuthService auth = new AuthService(users, passwords, jwt, redis);

    @Test
    void loginAcceptsNewPasswordAndRejectsPreviousOne() {
        User user = User.builder().email("student@konkuk.ac.kr").password(passwords.encode("new123")).role(UserRole.USER).build();
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        assertThat(auth.login(new LoginRequest(user.getEmail(), "new123")).accessToken()).isNotBlank();
        assertThatThrownBy(() -> auth.login(new LoginRequest(user.getEmail(), "old123")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private String refreshTokenForActiveUser() {
        String email = "student@konkuk.ac.kr";
        User user = User.builder().email(email).role(UserRole.USER).build();
        when(users.findByEmail(email)).thenReturn(Optional.of(user));
        return jwt.createRefreshToken(email);
    }

    @Test
    void refreshTokenDeletedBeforeOrDuringReissueCannotBeRestored() {
        String token = refreshTokenForActiveUser();
        assertThatThrownBy(() -> auth.reissue(new ReissueRequest(token))).isInstanceOf(IllegalArgumentException.class);
        when(redis.getValues("RT:student@konkuk.ac.kr")).thenReturn(token);
        when(redis.replaceIfMatches(anyString(), anyString(), anyString(), any())).thenReturn(false);
        assertThatThrownBy(() -> auth.reissue(new ReissueRequest(token))).isInstanceOf(IllegalArgumentException.class);
        verify(redis).replaceIfMatches(eq("RT:student@konkuk.ac.kr"), eq(token), anyString(), any());
        verify(redis, never()).setValues(anyString(), anyString(), any());
    }

    @Test
    void ordinaryRefreshUsesAtomicReplacementAndAccessTokenStillCannotRefresh() {
        String token = refreshTokenForActiveUser();
        when(redis.getValues("RT:student@konkuk.ac.kr")).thenReturn(token);
        when(redis.replaceIfMatches(anyString(), eq(token), anyString(), any())).thenReturn(true);
        assertThat(auth.reissue(new ReissueRequest(token)).refreshToken()).isNotBlank();
        assertThatThrownBy(() -> auth.reissue(new ReissueRequest(jwt.createAccessToken("student@konkuk.ac.kr"))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
