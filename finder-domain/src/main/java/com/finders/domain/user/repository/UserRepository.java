package com.finders.domain.user.repository;

import com.finders.domain.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    // 이메일로 가입된 유저 찾는 쿼리 메소드
    Optional<User> findByEmail(String email);

    // 유저 삭제 (탈퇴)
    void deleteByEmail(String email);
}