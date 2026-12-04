package com.example.demo.controller;

import com.example.demo.dto.PageResponse;
import com.example.demo.entity.SecurityAuditLog;
import com.example.demo.repository.SecurityAuditLogRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only endpoint for inspecting persisted authentication and privilege audit logs.
 */
@RestController
@RequestMapping("/api/admin/audit-logs")
public class AdminAuditController {

    private final SecurityAuditLogRepository auditLogRepository;

    public AdminAuditController(SecurityAuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PageResponse<SecurityAuditLog>> listAuditLogs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String eventType) {
        int clampedPage = Math.max(0, page);
        int clampedSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(clampedPage, clampedSize);

        Page<SecurityAuditLog> results = (eventType != null && !eventType.isBlank())
                ? auditLogRepository.findByEventTypeOrderByCreatedAtDesc(eventType.trim(), pageable)
                : auditLogRepository.findAllByOrderByCreatedAtDesc(pageable);

        return ResponseEntity.ok(new PageResponse<>(
                results.getContent(),
                results.getNumber(),
                results.getSize(),
                results.getTotalElements(),
                results.getTotalPages(),
                results.isLast()
        ));
    }
}
