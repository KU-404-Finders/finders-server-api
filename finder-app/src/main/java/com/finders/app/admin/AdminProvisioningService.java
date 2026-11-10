package com.finders.app.admin;

import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.nio.charset.StandardCharsets;

/** Invoked only by opt-in server bootstrap, never by a public registration endpoint. */
@Service @RequiredArgsConstructor
public class AdminProvisioningService {
    private final UserRepository users;
    private final PasswordEncoder encoder;

    @Transactional
    public void provision(String email, String name, String password) {
        if (email == null || email.length() > 255 || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
                || name == null || name.isBlank() || name.length() > 100
                || password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new IllegalStateException("관리자 초기 설정을 확인하세요: 유효한 이메일/이름과 12자 이상·UTF-8 72바이트 이하 비밀번호가 필요합니다.");
        var existing = users.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().getRole() != UserRole.ADMIN)
                throw new IllegalStateException("관리자 초기 이메일이 일반 회원과 겹칩니다. 별도 이메일을 사용하세요.");
            return; // Never overwrite an existing password or silently promote a normal account.
        }
        users.save(User.builder().email(email).name(name).password(encoder.encode(password)).role(UserRole.ADMIN).build());
    }
}
