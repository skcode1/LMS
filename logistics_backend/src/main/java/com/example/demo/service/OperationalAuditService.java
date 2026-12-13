package com.example.demo.service;

import com.example.demo.entity.OperationalAuditHistory;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.example.demo.security.AuditHmacService;
import com.example.demo.security.ClientIpResolver;
import com.example.demo.security.TenantContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Append-only operational audit service participating in the caller's database transaction
 * so audit rows commit if and only if the operational mutation commits.
 */
@Slf4j
@Service
public class OperationalAuditService {

    private final OperationalAuditHistoryRepository auditHistoryRepository;
    private final ObjectMapper objectMapper;
    private AuditHmacService auditHmacService = new AuditHmacService();
    private ClientIpResolver clientIpResolver = ClientIpResolver.defaultUntrusted();

    public OperationalAuditService(OperationalAuditHistoryRepository auditHistoryRepository,
                                   ObjectMapper objectMapper) {
        this.auditHistoryRepository = auditHistoryRepository;
        this.objectMapper = objectMapper;
    }

    @Autowired(required = false)
    public void setAuditHmacService(AuditHmacService auditHmacService) {
        if (auditHmacService != null) {
            this.auditHmacService = auditHmacService;
        }
    }

    @Autowired(required = false)
    public void setClientIpResolver(ClientIpResolver clientIpResolver) {
        if (clientIpResolver != null) {
            this.clientIpResolver = clientIpResolver;
        }
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(String entityType,
                       String entityId,
                       String action,
                       Object previousState,
                       Object newState,
                       String summary) {
        recordOperation(entityType, entityId, action, null, null, previousState, newState,
                null, null, summary);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void recordOperation(String entityType,
                                String entityId,
                                String action,
                                Long previousVersion,
                                Long newVersion,
                                Object previousState,
                                Object newState,
                                String deltaSummary,
                                String referenceCode,
                                String summary) {
        OperationalAuditHistory entry = new OperationalAuditHistory();
        entry.setOrganizationId(TenantContext.resolveCurrentOrganizationId());
        entry.setEntityType(truncate(entityType, 64));
        entry.setEntityId(truncate(entityId, 64));
        entry.setAction(truncate(action, 64));
        entry.setActorEmail(truncate(resolveActor(), 255));
        entry.setActorRole(truncate(resolveActorRole(), 32));
        entry.setCorrelationId(truncate(MDC.get("correlationId"), 64));
        entry.setIdempotencyKey(truncate(IdempotencyService.currentIdempotencyKey(), 128));
        entry.setPreviousVersion(previousVersion);
        entry.setNewVersion(newVersion);
        entry.setPreviousState(serialize(previousState));
        entry.setNewState(serialize(newState));
        entry.setDeltaSummary(truncate(deltaSummary, 512));
        entry.setReferenceCode(truncate(referenceCode, 128));
        entry.setSummary(truncate(summary, 512));
        entry.setCreatedAt(Instant.now());
        HttpServletRequest currentReq = resolveCurrentRequest();
        if (currentReq != null) {
            entry.setIpAddress(truncate(clientIpResolver.resolveClientIp(currentReq), 64));
            entry.setUserAgent(truncate(currentReq.getHeader("User-Agent"), 255));
        }
        String previousHmac = auditHistoryRepository.findTopByOrderByIdDesc()
                .map(OperationalAuditHistory::getEntryHmac)
                .filter(h -> h != null && !h.isBlank())
                .orElse("GENESIS");
        entry.setEntryHmac(auditHmacService.signFields(
                previousHmac,
                entry.getOrganizationId(),
                entry.getEntityType(),
                entry.getEntityId(),
                entry.getAction(),
                entry.getActorEmail(),
                entry.getPreviousVersion(),
                entry.getNewVersion(),
                entry.getSummary(),
                entry.getCreatedAt()
        ));

        auditHistoryRepository.save(entry);
        log.info("OPERATIONAL_AUDIT entityType={} entityId={} action={} actor={} role={} ver={}->{} ref={} summary={}",
                entry.getEntityType(), entry.getEntityId(), entry.getAction(),
                entry.getActorEmail(), entry.getActorRole(),
                previousVersion, newVersion, referenceCode, entry.getSummary());
    }

    private HttpServletRequest resolveCurrentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            return servletAttrs.getRequest();
        }
        return null;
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

    private String resolveActorRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return "SYSTEM";
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(r -> r.startsWith("ROLE_") ? r.substring(5) : r)
                .findFirst()
                .orElse("SYSTEM");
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
