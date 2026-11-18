package com.finders.domain.block;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.*;
import java.util.*;

public interface UserBlockRepository extends JpaRepository<UserBlock, Long> {
    void deleteByBlockerIdOrBlockedId(Long blockerId, Long blockedId);

    Optional<UserBlock> findByBlockerIdAndBlockedId(Long blockerId, Long blockedId);
    void deleteByBlockerIdAndBlockedId(Long blockerId, Long blockedId);
    Slice<UserBlock> findByBlockerIdOrderByIdDesc(Long blockerId, Pageable pageable);
    @Query("select count(b) > 0 from UserBlock b where (b.blockerId = :a and b.blockedId = :c) "
            + "or (b.blockerId = :c and b.blockedId = :a)")
    boolean existsBetween(@Param("a") Long a, @Param("c") Long c);
    @Query("select b.blockedId from UserBlock b where b.blockerId = :id")
    List<Long> findBlockedIds(@Param("id") Long id);
}
