package com.example.demo.controller;

import com.example.demo.dto.OperationalAuditHistoryDto;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.OperationalAuditHistory;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.example.demo.security.SortAllowListValidator;
import com.example.demo.security.TenantContext;
import java.time.Instant;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
    public ResponseEntity<PageResponse<OperationalAuditHistoryDto>> list(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actorEmail,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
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

        String normType = normalizeUpper(entityType);
        String normId = normalize(entityId);
        String normAction = normalizeUpper(action);
        String normActor = normalize(actorEmail);

        String orgId = TenantContext.resolveCurrentOrganizationId();
        Page<OperationalAuditHistory> results = auditHistoryRepository.findFiltered(
                orgId, normType, normId, normAction, normActor, from, to, validated);
        java.util.List<OperationalAuditHistoryDto> dtos = results.getContent().stream()
                .map(OperationalAuditHistoryDto::fromEntity)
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

    private String normalize(String value) {
        return value != null && !value.isBlank() ? value.trim() : null;
    }

    private String normalizeUpper(String value) {
        return value != null && !value.isBlank() ? value.trim().toUpperCase() : null;
    }
}
