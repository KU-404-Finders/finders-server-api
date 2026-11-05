package com.finders.domain.user.repository;

import com.finders.domain.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {
    @Query("select u from User u where :keyword = '' or lower(u.email) like lower(concat('%', :keyword, '%')) "
            + "or lower(u.name) like lower(concat('%', :keyword, '%')) order by u.id desc")
    org.springframework.data.domain.Slice<User> searchForAdmin(@Param("keyword") String keyword,
            org.springframework.data.domain.Pageable pageable);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForModeration(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForChatCreation(@Param("id") Long id);

    // 이메일로 가입된 유저 찾는 쿼리 메소드
    Optional<User> findByEmail(String email);

    // 유저 삭제 (탈퇴)
    void deleteByEmail(String email);
}
