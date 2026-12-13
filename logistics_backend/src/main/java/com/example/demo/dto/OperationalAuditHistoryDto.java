package com.example.demo.dto;

import com.example.demo.entity.OperationalAuditHistory;
import java.time.Instant;

public record OperationalAuditHistoryDto(
        Long id,
        String entityType,
        String entityId,
        String action,
        String actorEmail,
        String actorRole,
        String organizationId,
        String correlationId,
        String idempotencyKey,
        Long previousVersion,
        Long newVersion,
        String deltaSummary,
        String referenceCode,
        String previousState,
        String newState,
        String summary,
        String ipAddress,
        String userAgent,
        String entryHmac,
        Instant createdAt
) {
    public static OperationalAuditHistoryDto fromEntity(OperationalAuditHistory e) {
        return new OperationalAuditHistoryDto(
                e.getId(),
                e.getEntityType(),
                e.getEntityId(),
                e.getAction(),
                e.getActorEmail(),
                e.getActorRole(),
                e.getOrganizationId(),
                e.getCorrelationId(),
                e.getIdempotencyKey(),
                e.getPreviousVersion(),
                e.getNewVersion(),
                e.getDeltaSummary(),
                e.getReferenceCode(),
                e.getPreviousState(),
                e.getNewState(),
                e.getSummary(),
                e.getIpAddress(),
                e.getUserAgent(),
                e.getEntryHmac(),
                e.getCreatedAt()
        );
    }
}
