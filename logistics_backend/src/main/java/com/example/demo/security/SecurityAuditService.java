package com.example.demo.security;

import com.example.demo.entity.SecurityAuditLog;
import com.example.demo.repository.SecurityAuditLogRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists structured IAM security audit logs independently of caller transactions
 * and emits structured SLF4J events for centralized log aggregation.
 */
@Slf4j
@Service
public class SecurityAuditService {

    private final SecurityAuditLogRepository auditLogRepository;

    public SecurityAuditService(SecurityAuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String eventType,
                       String actorEmail,
                       String targetEmail,
                       String ipAddress,
                       String userAgent,
                       String outcome,
                       String details) {
        SecurityAuditLog entry = new SecurityAuditLog();
        entry.setEventType(truncate(eventType, 64));
        entry.setActorEmail(truncate(actorEmail, 255));
        entry.setTargetEmail(truncate(targetEmail, 255));
        entry.setIpAddress(truncate(ipAddress, 64));
        entry.setUserAgent(truncate(userAgent, 255));
        entry.setOutcome(truncate(outcome, 32));
        entry.setDetails(truncate(details, 512));

        auditLogRepository.save(entry);
        log.info("SECURITY_AUDIT eventType={} outcome={} actor={} target={} ip={} details={}",
                entry.getEventType(), entry.getOutcome(), entry.getActorEmail(),
                entry.getTargetEmail(), entry.getIpAddress(), entry.getDetails());
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
