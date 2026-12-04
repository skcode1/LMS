package com.example.demo.controller;

import com.example.demo.dto.PageResponse;
import com.example.demo.entity.OperationalAuditHistory;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.example.demo.security.SortAllowListValidator;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operator & Admin query endpoint for inspecting operational entity state transitions.
 */
@RestController
@RequestMapping("/api/audit/operations")
public class OperationalAuditController {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "entityType", "entityId", "action", "actorEmail", "createdAt"
    );

    private final OperationalAuditHistoryRepository auditHistoryRepository;

    public OperationalAuditController(OperationalAuditHistoryRepository auditHistoryRepository) {
        this.auditHistoryRepository = auditHistoryRepository;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<PageResponse<OperationalAuditHistory>> list(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @PageableDefault(page = 0, size = 25, sort = "createdAt") Pageable pageable,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "desc") String dir) {
        Pageable validated = SortAllowListValidator.validateWithExplicitParams(
                pageable,
                sort,
                dir,
                ALLOWED_SORT_FIELDS,
                Sort.by(Sort.Direction.DESC, "createdAt"),
                SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);

        Page<OperationalAuditHistory> results;
        boolean hasType = entityType != null && !entityType.isBlank();
        boolean hasId = entityId != null && !entityId.isBlank();
        if (hasType && hasId) {
            results = auditHistoryRepository.findByEntityTypeAndEntityId(
                    entityType.trim().toUpperCase(), entityId.trim(), validated);
        } else if (hasType) {
            results = auditHistoryRepository.findByEntityType(
                    entityType.trim().toUpperCase(), validated);
        } else if (hasId) {
            results = auditHistoryRepository.findByEntityId(entityId.trim(), validated);
        } else {
            results = auditHistoryRepository.findAll(validated);
        }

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
