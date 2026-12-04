package com.example.demo.repository;

import com.example.demo.entity.OperationalAuditHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OperationalAuditHistoryRepository extends JpaRepository<OperationalAuditHistory, Long> {

    Page<OperationalAuditHistory> findByEntityTypeAndEntityId(
            String entityType, String entityId, Pageable pageable);

    Page<OperationalAuditHistory> findByEntityType(String entityType, Pageable pageable);

    Page<OperationalAuditHistory> findByEntityId(String entityId, Pageable pageable);
}
