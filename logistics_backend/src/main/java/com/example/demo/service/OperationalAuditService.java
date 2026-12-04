package com.example.demo.service;

import com.example.demo.entity.OperationalAuditHistory;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Records state-changing operational events for Orders, Shipments, Inventory, and Vehicles
 * in `operational_audit_history`.
 */
@Slf4j
@Service
public class OperationalAuditService {

    private final OperationalAuditHistoryRepository auditHistoryRepository;
    private final ObjectMapper objectMapper;

    public OperationalAuditService(OperationalAuditHistoryRepository auditHistoryRepository,
                                   ObjectMapper objectMapper) {
        this.auditHistoryRepository = auditHistoryRepository;
        this.objectMapper = objectMapper;
    }

    public void record(String entityType,
                       String entityId,
                       String action,
                       Object previousState,
                       Object newState,
                       String summary) {
        OperationalAuditHistory entry = new OperationalAuditHistory();
        entry.setEntityType(truncate(entityType, 64));
        entry.setEntityId(truncate(entityId, 64));
        entry.setAction(truncate(action, 64));
        entry.setActorEmail(truncate(resolveActor(), 255));
        entry.setPreviousState(serialize(previousState));
        entry.setNewState(serialize(newState));
        entry.setSummary(truncate(summary, 512));

        auditHistoryRepository.save(entry);
        log.info("OPERATIONAL_AUDIT entityType={} entityId={} action={} actor={} summary={}",
                entry.getEntityType(), entry.getEntityId(), entry.getAction(),
                entry.getActorEmail(), entry.getSummary());
    }

    private String resolveActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()
                || auth instanceof AnonymousAuthenticationToken
                || auth.getName() == null || auth.getName().isBlank()) {
            return "SYSTEM";
        }
        return auth.getName();
    }

    private String serialize(Object state) {
        if (state == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(state);
        } catch (JsonProcessingException ex) {
            return String.valueOf(state);
        }
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
