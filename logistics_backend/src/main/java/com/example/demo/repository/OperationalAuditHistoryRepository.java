package com.example.demo.repository;

import com.example.demo.entity.OperationalAuditHistory;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Append-only operational audit repository; no update or delete endpoints are exposed.
 */
@Repository
public interface OperationalAuditHistoryRepository extends JpaRepository<OperationalAuditHistory, Long> {

    Page<OperationalAuditHistory> findByEntityTypeAndEntityId(
            String entityType, String entityId, Pageable pageable);

    Page<OperationalAuditHistory> findByEntityType(String entityType, Pageable pageable);

    Page<OperationalAuditHistory> findByEntityId(String entityId, Pageable pageable);

    @Query("SELECT o FROM OperationalAuditHistory o "
            + "WHERE (:entityType IS NULL OR o.entityType = :entityType) "
            + "AND (:entityId IS NULL OR o.entityId = :entityId) "
            + "AND (:action IS NULL OR o.action = :action) "
            + "AND (:actorEmail IS NULL OR LOWER(o.actorEmail) = LOWER(:actorEmail)) "
            + "AND (:fromTs IS NULL OR o.createdAt >= :fromTs) "
            + "AND (:toTs IS NULL OR o.createdAt <= :toTs)")
    Page<OperationalAuditHistory> findFiltered(
            @Param("entityType") String entityType,
            @Param("entityId") String entityId,
            @Param("action") String action,
            @Param("actorEmail") String actorEmail,
            @Param("fromTs") Instant fromTs,
            @Param("toTs") Instant toTs,
            Pageable pageable);
}
