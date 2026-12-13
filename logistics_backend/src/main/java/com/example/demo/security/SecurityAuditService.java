package com.example.demo.security;

import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.SecurityAuditLog;
import com.example.demo.repository.SecurityAuditLogRepository;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists immutable structured IAM security audit logs independently of caller transactions
 * and emits structured SLF4J events for centralized log aggregation.
 */
@Slf4j
@Service
public class SecurityAuditService {

    private static final String CORRELATION_ID_MDC_KEY = "correlationId";

    private final SecurityAuditLogRepository auditLogRepository;
    private AuditHmacService auditHmacService = new AuditHmacService();

    public SecurityAuditService(SecurityAuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAuditHmacService(AuditHmacService auditHmacService) {
        if (auditHmacService != null) {
            this.auditHmacService = auditHmacService;
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String eventType,
                       String actorEmail,
                       String targetEmail,
                       String ipAddress,
                       String userAgent,
                       String outcome,
                       String details) {
        SecurityAuditEventType parsed = SecurityAuditEventType.valueOf(eventType);
        record(parsed, actorEmail, targetEmail, null, null, ipAddress, userAgent, outcome, null, details);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(SecurityAuditEventType eventType,
                       String actorEmail,
                       String targetEmail,
                       String ipAddress,
                       String userAgent,
                       String outcome,
                       String details) {
        record(eventType, actorEmail, targetEmail, null, null, ipAddress, userAgent, outcome, null, details);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(SecurityAuditEventType eventType,
                       String actorEmail,
                       String targetEmail,
                       String role,
                       String portalRequested,
                       String ipAddress,
                       String userAgent,
                       String outcome,
                       String failureReason,
                       String details) {
        SecurityAuditLog entry = new SecurityAuditLog();
        entry.setOrganizationId(TenantContext.resolveCurrentOrganizationId());
        entry.setEventType(eventType);
        entry.setActorEmail(truncate(actorEmail, 255));
        entry.setTargetEmail(truncate(targetEmail, 255));
        entry.setRole(truncate(role, 32));
        entry.setPortalRequested(truncate(portalRequested, 32));
        entry.setIpAddress(truncate(ipAddress, 64));
        entry.setUserAgent(truncate(userAgent, 255));
        entry.setOutcome(truncate(outcome, 32));
        entry.setFailureReason(truncate(failureReason, 512));
        entry.setCorrelationId(truncate(MDC.get(CORRELATION_ID_MDC_KEY), 64));
        entry.setDetails(truncate(details, 512));
        entry.setCreatedAt(Instant.now());
        String previousHmac = auditLogRepository.findTopByOrderByIdDesc()
                .map(SecurityAuditLog::getEntryHmac)
                .filter(h -> h != null && !h.isBlank())
                .orElse("GENESIS");
        entry.setEntryHmac(auditHmacService.signFields(
                previousHmac,
                entry.getOrganizationId(),
                entry.getEventType(),
                entry.getActorEmail(),
                entry.getTargetEmail(),
                entry.getOutcome(),
                entry.getIpAddress(),
                entry.getCreatedAt()
        ));

        auditLogRepository.save(entry);
        log.info("SECURITY_AUDIT eventType={} outcome={} actor={} target={} role={} portal={} ip={} correlationId={} details={}",
                entry.getEventType(), entry.getOutcome(), entry.getActorEmail(),
                entry.getTargetEmail(), entry.getRole(), entry.getPortalRequested(),
                entry.getIpAddress(), entry.getCorrelationId(), entry.getDetails());
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
