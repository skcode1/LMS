package com.example.demo.dto;

import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.SecurityAuditLog;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

public record SecurityAuditLogDto(
        Long id,
        SecurityAuditEventType eventType,
        String actorEmail,
        String targetEmail,
        String role,
        String portalRequested,
        String ipAddress,
        String userAgent,
        String outcome,
        String failureReason,
        String correlationId,
        String details,
        String organizationId,
        String entryHmac,
        Instant createdAt
) {
    @JsonProperty("timestamp")
    public Instant timestamp() {
        return createdAt;
    }

    public static SecurityAuditLogDto fromEntity(SecurityAuditLog e) {
        return new SecurityAuditLogDto(
                e.getId(),
                e.getEventType(),
                e.getActorEmail(),
                e.getTargetEmail(),
                e.getRole(),
                e.getPortalRequested(),
                e.getIpAddress(),
                e.getUserAgent(),
                e.getOutcome(),
                e.getFailureReason(),
                e.getCorrelationId(),
                e.getDetails(),
                e.getOrganizationId(),
                e.getEntryHmac(),
                e.getCreatedAt()
        );
    }
}
