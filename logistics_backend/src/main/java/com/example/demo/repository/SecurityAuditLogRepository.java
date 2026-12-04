package com.example.demo.repository;

import com.example.demo.entity.SecurityAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SecurityAuditLogRepository extends JpaRepository<SecurityAuditLog, Long> {

    Page<SecurityAuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<SecurityAuditLog> findByEventTypeOrderByCreatedAtDesc(String eventType, Pageable pageable);
}
