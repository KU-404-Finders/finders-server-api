package com.finders.app.auth;

import com.finders.app.auth.config.SecurityConfig;
import com.finders.app.auth.controller.*;
import com.finders.app.auth.jwt.*;
import com.finders.app.auth.service.AuthService;
import com.finders.common.dto.LoginResponse;
import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import com.finders.domain.user.service.UserWithdrawalService;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import jakarta.servlet.Filter;
import java.util.Optional;
import java.util.Date;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WithdrawalSecurityTest {
    static final String EMAIL = "student@konkuk.ac.kr";
    static final String SECRET = "test-only-secret-with-at-least-thirty-two-bytes";
    @Configuration @EnableWebMvc
    @Import({SecurityConfig.class, JwtAuthenticationFilter.class, UserWithdrawalController.class, AuthController.class})
    static class Config {
        @Bean JwtProvider jwt() { return new JwtProvider(SECRET, 3600, 7200); }
        @Bean UserRepository users() { return mock(UserRepository.class); }
        @Bean UserWithdrawalService withdrawals() { return mock(UserWithdrawalService.class); }
        @Bean AuthService auth() { return mock(AuthService.class); }
    }
    AnnotationConfigWebApplicationContext context;
    MockMvc mvc;
    JwtProvider jwt;
    UserRepository users;
    UserWithdrawalService withdrawals;
    @BeforeEach void setup() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext()); context.register(Config.class); context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        jwt = context.getBean(JwtProvider.class); users = context.getBean(UserRepository.class);
        withdrawals = context.getBean(UserWithdrawalService.class);
    }
    @AfterEach void close() { context.close(); }
    void account(long id, boolean suspended) {
        var user = User.builder().email(EMAIL).name("학생").password("hash").role(UserRole.USER).build();
        ReflectionTestUtils.setField(user, "id", id); user.setSuspension(suspended, "test");
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
    }
    @Test void suspendedLoginProvidesOnlyWithdrawalTokenAndDoesNotLogIn() throws Exception {
        String token = jwt.createWithdrawalToken(EMAIL, 1L);
        when(context.getBean(AuthService.class).login(any())).thenReturn(
                new LoginResponse(null, null, 1L, null, false, true, token));
        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                .content("{\"email\":\"student@konkuk.ac.kr\",\"password\":\"test1234\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data.suspended").value(true))
                .andExpect(jsonPath("$.data.withdrawalToken").value(token))
                .andExpect(jsonPath("$.data.accessToken").isEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isEmpty());
    }
    @Test void suspendedAccountCanWithdrawWithAccessOrDedicatedToken() throws Exception {
        account(1, true);
        for (String token : new String[]{jwt.createAccessToken(EMAIL, 1L), jwt.createWithdrawalToken(EMAIL, 1L)}) {
            mvc.perform(delete("/api/v1/auth/withdraw").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        }
        verify(withdrawals, times(2)).withdraw(1L);
    }
    @Test void withdrawalTokenCannotAuthorizeOtherEndpointsEvenForActiveAccount() throws Exception {
        account(1, false);
        String token = jwt.createWithdrawalToken(EMAIL, 1L);
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/withdraw").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        verifyNoInteractions(withdrawals);
    }
    @Test void previousAccountsTokensCannotDeleteRejoinedAccount() throws Exception {
        account(25, false);
        for (String token : new String[]{jwt.createAccessToken(EMAIL, 10L), jwt.createWithdrawalToken(EMAIL, 10L)}) {
            mvc.perform(delete("/api/v1/auth/withdraw").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(withdrawals);
    }
    @Test void legacyExpiredTamperedAndAnonymousTokensCannotWithdraw() throws Exception {
        account(1, false);
        var key = io.jsonwebtoken.security.Keys.hmacShaKeyFor(SECRET.getBytes());
        String legacy = io.jsonwebtoken.Jwts.builder().subject(EMAIL).claim("token_type", "ACCESS")
                .expiration(new Date(System.currentTimeMillis() + 60000)).signWith(key).compact();
        String expired = io.jsonwebtoken.Jwts.builder().subject(EMAIL).claim("user_id", 1L)
                .claim("token_type", "WITHDRAWAL").expiration(new Date(0)).signWith(key).compact();
        for (String token : new String[]{legacy, expired, "invalid", jwt.createRefreshToken(EMAIL, 1L)}) {
            mvc.perform(delete("/api/v1/auth/withdraw").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(delete("/api/v1/auth/withdraw")).andExpect(status().isForbidden());
        verifyNoInteractions(withdrawals);
    }
}
