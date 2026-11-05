package com.finders.app.admin;

import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.mockito.ArgumentCaptor;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminProvisioningServiceTest {
    final UserRepository users = mock(UserRepository.class);
    final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    final AdminProvisioningService service = new AdminProvisioningService(users, encoder);
    @Test void createsAdminWithEncodedPassword() {
        service.provision("admin@example.com", "관리자", "test-password-123");
        var captor = ArgumentCaptor.forClass(User.class); verify(users).save(captor.capture());
        var user = captor.getValue();
        assertThat(user.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(user.getPassword()).isNotEqualTo("test-password-123");
        assertThat(encoder.matches("test-password-123", user.getPassword())).isTrue();
    }
    @Test void doesNotPromoteNormalAccountOrResetExistingAdminPassword() {
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.of(User.builder().role(UserRole.USER).build()));
        assertThatThrownBy(() -> service.provision("admin@example.com", "관리자", "test-password-123"))
                .isInstanceOf(IllegalStateException.class);
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.of(User.builder().role(UserRole.ADMIN).password("existing").build()));
        service.provision("admin@example.com", "관리자", "test-password-123");
        verify(users, never()).save(any());
    }
    @Test void rejectsWeakOrBcryptOversizedSecretsAndMissingEmail() {
        for (String password : new String[]{"short", "가".repeat(25)})
            assertThatThrownBy(() -> service.provision("admin@example.com", "관리자", password)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.provision("", "관리자", "test-password-123")).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(users);
    }
}
