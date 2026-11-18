package com.finders.domain.user.service;

import com.finders.common.dto.*;
import com.finders.common.exception.PasswordResetUnavailableException;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.domain.UserRole;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.email.service.EmailService;
import com.finders.external.redis.service.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordResetStore store = mock(PasswordResetStore.class);
    private final RedisService redis = mock(RedisService.class);
    private final EmailService email = mock(EmailService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final PasswordResetService service = new PasswordResetService(users, store, redis, email, passwords, events);
    private static final String EMAIL = "student@konkuk.ac.kr";
    private final String selector = PasswordResetSecrets.fingerprint(EMAIL);
    private final String token = selector + "." + PasswordResetSecrets.randomToken();

    private User account() {
        var user = User.builder().email(EMAIL).password("old").build();
        org.springframework.test.util.ReflectionTestUtils.setField(user, "id", 1L);
        return user;
    }

    @Test
    void requestingDoesNotQueryMembershipOrSendEmailInRequestThread() {
        service.requestReset(new PasswordResetRequest(EMAIL), "127.0.0.1");
        verifyNoInteractions(users, email);
        var event = ArgumentCaptor.forClass(PasswordResetRequested.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().email()).isEqualTo(EMAIL);
        verify(store).start(eq(selector), eq(event.getValue().generation()), eq(PasswordResetService.CODE_TTL));
    }

    @Test
    void queueRejectionCancelsChallengeAndReportsUnavailable() {
        doThrow(new TaskRejectedException("busy")).when(events).publishEvent(any(PasswordResetRequested.class));
        assertThatThrownBy(() -> service.requestReset(new PasswordResetRequest(EMAIL), "ip"))
                .isInstanceOf(PasswordResetUnavailableException.class);
        verify(store).cancel(eq(selector), anyString());
    }

    @Test
    void unknownEmailDoesNotSendCode() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.empty());
        service.deliverCode(new PasswordResetRequested(EMAIL, "generation"));
        verify(store).cancel(selector, "generation");
        verifyNoInteractions(email);
    }

    @Test
    void deliveryStoresOnlyCodeHashAndOnlyCurrentRequestSendsEmail() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(account()));
        when(email.generateAuthCode()).thenReturn("012345");
        when(store.issueCode(eq(selector), eq("generation"), eq("1:" + EMAIL), anyString(), any())).thenReturn(true);
        service.deliverCode(new PasswordResetRequested(EMAIL, "generation"));
        var hash = ArgumentCaptor.forClass(String.class);
        verify(store).issueCode(eq(selector), eq("generation"), eq("1:" + EMAIL), hash.capture(), eq(PasswordResetService.CODE_TTL));
        assertThat(passwords.matches("012345", hash.getValue())).isTrue();
        verify(email).sendPasswordResetCode(EMAIL, "012345");
        service.deliverCode(new PasswordResetRequested(EMAIL, "stale"));
        verify(email, times(1)).sendPasswordResetCode(anyString(), anyString());
    }

    @Test
    void mailFailureInvalidatesItsCode() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(account()));
        when(email.generateAuthCode()).thenReturn("012345");
        when(store.issueCode(anyString(), anyString(), anyString(), anyString(), any())).thenReturn(true);
        doThrow(new IllegalStateException("smtp failure")).when(email).sendPasswordResetCode(anyString(), anyString());
        assertThatThrownBy(() -> service.deliverCode(new PasswordResetRequested(EMAIL, "generation")))
                .isInstanceOf(PasswordResetUnavailableException.class);
        verify(store).cancel(selector, "generation");
    }

    @Test
    void verifiedCodeYieldsLongTokenButOnlyItsFingerprintIsStored() {
        String hash = passwords.encode("012345");
        when(store.codeHash(selector)).thenReturn(hash);
        when(store.verifyAndIssueToken(eq(selector), eq(hash), eq(true), anyString(), any())).thenReturn(true);
        var result = service.verifyCode(new PasswordResetVerifyRequest(EMAIL, "012345"), "ip");
        assertThat(result.resetToken()).matches("[a-f0-9]{64}\\.[A-Za-z0-9_-]{43}");
        assertThat(result.expiresInSeconds()).isEqualTo(600);
        verify(store).verifyAndIssueToken(selector, hash, true,
                PasswordResetSecrets.fingerprint(result.resetToken()), PasswordResetService.TOKEN_TTL);
    }

    @Test
    void wrongExpiredAndConsumedCodeNeverYieldToken() {
        when(store.codeHash(selector)).thenReturn(null);
        assertThatThrownBy(() -> service.verifyCode(new PasswordResetVerifyRequest(EMAIL, "012345"), "ip"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(store, never()).verifyAndIssueToken(anyString(), anyString(), anyBoolean(), anyString(), any());
        String hash = passwords.encode("012345");
        when(store.codeHash(selector)).thenReturn(hash);
        assertThatThrownBy(() -> service.verifyCode(new PasswordResetVerifyRequest(EMAIL, "999999"), "ip"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(store).verifyAndIssueToken(eq(selector), eq(hash), eq(false), anyString(), any());
    }

    @Test
    void passwordMismatchDoesNotConsumeToken() {
        assertThatThrownBy(() -> service.confirmReset(new PasswordResetConfirmRequest(token, "new123", "different123"), "ip"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(store, never()).consumeToken(anyString(), anyString());
        verifyNoInteractions(users, redis);
    }

    @Test
    void confirmationRehashesPasswordRevokesRefreshAndPublishesNotification() {
        User user = User.builder().email(EMAIL).password(passwords.encode("old123")).name("홍길동").role(UserRole.USER).build();
        when(store.consumeToken(selector, PasswordResetSecrets.fingerprint(token))).thenReturn("1:" + EMAIL);
        org.springframework.test.util.ReflectionTestUtils.setField(user, "id", 1L);
        when(users.findByIdForModeration(1L)).thenReturn(Optional.of(user));
        service.confirmReset(new PasswordResetConfirmRequest(token, "new123", "new123"), "ip");
        assertThat(passwords.matches("new123", user.getPassword())).isTrue();
        assertThat(passwords.matches("old123", user.getPassword())).isFalse();
        verify(redis).deleteValues("RT:USER:1");
        verify(events).publishEvent(new PasswordResetCompleted(EMAIL));
        verifyNoInteractions(email);
    }

    @Test
    void oldAccountResetTokenCannotChangeRejoinedAccountsPassword() {
        when(store.consumeToken(anyString(), anyString())).thenReturn("1:" + EMAIL);
        // 이전 ID가 삭제되었으므로 같은 이메일이 존재하더라도 재설정하지 않는다.
        when(users.findByIdForModeration(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.confirmReset(new PasswordResetConfirmRequest(token, "new123", "new123"), "ip"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(users, never()).findByEmail(anyString());
        verifyNoInteractions(redis, events);
    }

    @Test
    void expiredOrUsedTokenDoesNotChangePassword() {
        assertThatThrownBy(() -> service.confirmReset(new PasswordResetConfirmRequest(token, "new123", "new123"), "ip"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(users, redis, events);
    }

    @Test
    void malformedTokenNeverQueriesTokenStore() {
        assertThatThrownBy(() -> service.confirmReset(new PasswordResetConfirmRequest("invalid", "new123", "new123"), "ip"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(store, never()).consumeToken(anyString(), anyString());
    }

    @Test
    void refreshRevocationFailureDoesNotPublishCompletion() {
        when(store.consumeToken(anyString(), anyString())).thenReturn("1:" + EMAIL);
        when(users.findByIdForModeration(1L)).thenReturn(Optional.of(account()));
        doThrow(new IllegalStateException("down")).when(redis).deleteValues(anyString());
        assertThatThrownBy(() -> service.confirmReset(new PasswordResetConfirmRequest(token, "new123", "new123"), "ip"))
                .isInstanceOf(PasswordResetUnavailableException.class);
        verifyNoInteractions(events);
    }
}
