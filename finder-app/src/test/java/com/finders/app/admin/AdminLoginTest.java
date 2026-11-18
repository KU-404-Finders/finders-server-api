package com.finders.app.admin;

import com.finders.app.auth.service.AuthService;
import com.finders.app.auth.jwt.JwtProvider;
import com.finders.common.dto.*;
import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.redis.service.RedisService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminLoginTest {
    final UserRepository users = mock(UserRepository.class);
    final RedisService redis = mock(RedisService.class);
    final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    final JwtProvider jwt = new JwtProvider("test-only-secret-with-at-least-thirty-two-bytes", 3600, 7200);
    final AuthService auth = new AuthService(users, encoder, jwt, redis);
    @Test void loginReturnsRoleAndSuspensionAlsoBlocksRefresh() {
        var user = User.builder().email("admin@example.com").name("관리자")
                .password(encoder.encode("test-password-123")).role(UserRole.ADMIN).build();
        org.springframework.test.util.ReflectionTestUtils.setField(user, "id", 1L);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        var result = auth.login(new LoginRequest(user.getEmail(), "test-password-123"));
        assertThat(result.admin()).isTrue(); assertThat(result.role()).isEqualTo("ADMIN");
        assertThat(jwt.isAccessToken(result.accessToken())).isTrue();
        user.setSuspension(true, "test");
        var suspended = auth.login(new LoginRequest(user.getEmail(), "test-password-123"));
        assertThat(suspended.suspended()).isTrue();
        assertThat(suspended.accessToken()).isNull();
        assertThat(suspended.refreshToken()).isNull();
        assertThat(jwt.isWithdrawalToken(suspended.withdrawalToken())).isTrue();
        assertThatThrownBy(() -> auth.login(new LoginRequest(user.getEmail(), "wrong-password")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auth.reissue(new ReissueRequest(result.refreshToken())))
                .isInstanceOf(ResponseStatusException.class);
    }
}
