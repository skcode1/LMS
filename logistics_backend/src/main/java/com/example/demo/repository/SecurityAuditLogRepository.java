package com.example.demo.repository;

import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.SecurityAuditLog;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface SecurityAuditLogRepository
        extends JpaRepository<SecurityAuditLog, Long>, JpaSpecificationExecutor<SecurityAuditLog> {

    Optional<SecurityAuditLog> findTopByOrderByIdDesc();

    Page<SecurityAuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<SecurityAuditLog> findByEventTypeOrderByCreatedAtDesc(SecurityAuditEventType eventType, Pageable pageable);
}
