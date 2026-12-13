package com.example.demo.controller;

import com.example.demo.dto.PageResponse;
import com.example.demo.dto.SecurityAuditLogDto;
import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.SecurityAuditLog;
import com.example.demo.repository.SecurityAuditLogRepository;
import com.example.demo.security.TenantContext;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/audit-logs")
public class AdminAuditController {

    private final SecurityAuditLogRepository auditLogRepository;

    public AdminAuditController(SecurityAuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PageResponse<SecurityAuditLogDto>> listAuditLogs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String actorEmail,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        int clampedPage = Math.max(0, page);
        int clampedSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(
                clampedPage, clampedSize, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));

        SecurityAuditEventType parsedEventType = null;
        if (eventType != null && !eventType.isBlank()) {
            try {
                parsedEventType = SecurityAuditEventType.valueOf(eventType.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid audit eventType filter");
            }
        }

        final String orgId = TenantContext.resolveCurrentOrganizationId();
        final SecurityAuditEventType filterEventType = parsedEventType;
        Specification<SecurityAuditLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));
            if (filterEventType != null) {
                predicates.add(cb.equal(root.get("eventType"), filterEventType));
            }
            if (actorEmail != null && !actorEmail.isBlank()) {
                predicates.add(cb.equal(
                        cb.lower(root.get("actorEmail")),
                        actorEmail.trim().toLowerCase(Locale.ROOT)));
            }
            if (outcome != null && !outcome.isBlank()) {
                predicates.add(cb.equal(
                        cb.upper(root.get("outcome")),
                        outcome.trim().toUpperCase(Locale.ROOT)));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<SecurityAuditLog> results = auditLogRepository.findAll(spec, pageable);
        List<SecurityAuditLogDto> dtos = results.getContent().stream()
                .map(SecurityAuditLogDto::fromEntity)
                .toList();
        return ResponseEntity.ok(new PageResponse<>(
                dtos,
                results.getNumber(),
                results.getSize(),
                results.getTotalElements(),
                results.getTotalPages(),
                results.isLast()
        ));
    }
}
