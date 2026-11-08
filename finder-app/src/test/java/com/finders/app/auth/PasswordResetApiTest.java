package com.finders.app.auth;

import com.finders.app.auth.config.SecurityConfig;
import com.finders.app.auth.controller.PasswordResetController;
import com.finders.app.auth.controller.PasswordResetExceptionHandler;
import com.finders.app.auth.jwt.JwtAuthenticationFilter;
import com.finders.domain.user.repository.UserRepository;
import com.finders.app.auth.jwt.JwtProvider;
import com.finders.common.dto.PasswordResetVerifyResponse;
import com.finders.common.exception.PasswordResetRateLimitException;
import com.finders.common.exception.PasswordResetUnavailableException;
import com.finders.domain.user.service.PasswordResetService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PasswordResetApiTest {
    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtAuthenticationFilter.class, PasswordResetController.class, PasswordResetExceptionHandler.class})
    static class Config {
        @Bean UserRepository users() { return mock(UserRepository.class); }
        @Bean PasswordResetService resets() { return mock(PasswordResetService.class); }
        @Bean JwtProvider jwtProvider() {
            return new JwtProvider("test-only-secret-with-at-least-thirty-two-bytes", 3600, 7200);
        }
    }

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private PasswordResetService resets;

    @BeforeEach
    void prepare() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Config.class);
        context.refresh();
        resets = context.getBean(PasswordResetService.class);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @AfterEach void close() { context.close(); }

    @Test
    void allThreeEndpointsArePublicAndReturnTheirDocumentedPayloads() throws Exception {
        mvc.perform(post("/api/v1/auth/password-reset/request").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"student@konkuk.ac.kr\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data").doesNotExist());
        when(resets.verifyCode(any(), anyString())).thenReturn(new PasswordResetVerifyResponse("opaque-token", 600));
        mvc.perform(post("/api/v1/auth/password-reset/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"student@konkuk.ac.kr\",\"authCode\":\"012345\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.resetToken").value("opaque-token"))
                .andExpect(jsonPath("$.data.expiresInSeconds").value(600));
        mvc.perform(post("/api/v1/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"opaque-token\",\"newPassword\":\"new123\",\"newPasswordConfirm\":\"new123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        verify(resets).requestReset(any(), eq("127.0.0.1"));
        verify(resets).verifyCode(any(), eq("127.0.0.1"));
        verify(resets).confirmReset(any(), eq("127.0.0.1"));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "request|{\"email\":\"student@gmail.com\"}|email",
            "verify|{\"email\":\"student@konkuk.ac.kr\",\"authCode\":\"12345\"}|authCode",
            "confirm|{\"resetToken\":\"token\",\"newPassword\":\"abc\",\"newPasswordConfirm\":\"abc\"}|newPassword"
    }, delimiter = '|')
    void fieldValidationDoesNotCallServiceOrEchoRejectedSecrets(String endpoint, String json, String field) throws Exception {
        mvc.perform(post("/api/v1/auth/password-reset/" + endpoint).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors." + field).isString())
                .andExpect(jsonPath("$.success").value(false));
        verifyNoInteractions(resets);
    }

    @Test
    void rateLimitProvidesRetryAfterAndProxyHeadersCannotChooseClientIdentity() throws Exception {
        doThrow(new PasswordResetRateLimitException(60)).when(resets).requestReset(any(), anyString());
        mvc.perform(post("/api/v1/auth/password-reset/request").header("X-Forwarded-For", "spoofed")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"student@konkuk.ac.kr\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.success").value(false));
        verify(resets).requestReset(any(), eq("127.0.0.1"));
    }

    @Test
    void infrastructureAndUnexpectedFailuresDoNotExposeInternalMessages() throws Exception {
        doThrow(new PasswordResetUnavailableException()).when(resets).requestReset(any(), anyString());
        mvc.perform(post("/api/v1/auth/password-reset/request").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"student@konkuk.ac.kr\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.success").value(false));
        doThrow(new RuntimeException("private-credential")).when(resets).confirmReset(any(), anyString());
        mvc.perform(post("/api/v1/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"token\",\"newPassword\":\"new123\",\"newPasswordConfirm\":\"new123\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private-credential"))));
    }

    @Test
    void unrelatedProtectedRouteRemainsProtected() throws Exception {
        mvc.perform(get("/api/v1/users/me")).andExpect(status().isForbidden());
    }
}
