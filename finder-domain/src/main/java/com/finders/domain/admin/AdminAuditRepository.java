package com.finders.domain.admin;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.*;

public interface AdminAuditRepository extends JpaRepository<AdminAudit, Long> {
    Slice<AdminAudit> findAllByOrderByIdDesc(Pageable pageable);
}
