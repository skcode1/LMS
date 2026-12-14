package com.example.demo.service;

import com.example.demo.dto.DeliveryPartnerDto;
import com.example.demo.dto.DeliveryPartnerRequest;
import com.example.demo.entity.DeliveryPartner;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.exception.StaleStateConflictException;
import com.example.demo.repository.DeliveryPartnerRepository;
import com.example.demo.security.TenantContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryPartnerService {

    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private OperationalAuditService operationalAuditService;

    public DeliveryPartnerService(DeliveryPartnerRepository deliveryPartnerRepository) {
        this.deliveryPartnerRepository = deliveryPartnerRepository;
    }

    @Autowired(required = false)
    public void setOperationalAuditService(OperationalAuditService operationalAuditService) {
        this.operationalAuditService = operationalAuditService;
    }

    @Transactional(readOnly = true)
    public List<DeliveryPartnerDto> listPartners(boolean activeOnly) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        List<DeliveryPartner> partners = activeOnly
                ? deliveryPartnerRepository.findByOrganizationIdAndActiveTrueOrderByNameAsc(orgId)
                : deliveryPartnerRepository.findByOrganizationIdOrderByNameAsc(orgId);
        return partners.stream().map(this::toDto).collect(Collectors.toList());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DeliveryPartnerDto create(DeliveryPartnerRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        String normalizedCode = request.getPartnerCode().trim().toUpperCase(Locale.ROOT);
        if (deliveryPartnerRepository.existsByPartnerCodeAndOrganizationId(normalizedCode, orgId)) {
            throw new IllegalArgumentException("Delivery partner code already exists: " + normalizedCode);
        }

        DeliveryPartner partner = new DeliveryPartner();
        partner.setOrganizationId(orgId);
        partner.setPartnerCode(normalizedCode);
        partner.setName(request.getName().trim());
        partner.setContactEmail(trimOrNull(request.getContactEmail()));
        partner.setContactPhone(trimOrNull(request.getContactPhone()));
        partner.setServiceTier(parseTier(request.getServiceTier()));
        partner.setActive(request.getActive() != null ? request.getActive() : Boolean.TRUE);
        partner = deliveryPartnerRepository.saveAndFlush(partner);

        recordAudit(String.valueOf(partner.getId()), "DELIVERY_PARTNER_CREATED", null, partner.getVersion(),
                null, snapshot(partner), "created partner " + partner.getPartnerCode(),
                partner.getPartnerCode(), "Delivery partner registered: " + partner.getName());
        return toDto(partner);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<DeliveryPartnerDto> importPartners(List<DeliveryPartnerRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new IllegalArgumentException("Request body must contain at least one delivery partner");
        }
        if (requests.size() > 500) {
            throw new IllegalArgumentException("Batch import cannot exceed 500 delivery partners per request");
        }

        String orgId = TenantContext.resolveCurrentOrganizationId();
        List<DeliveryPartnerDto> results = new java.util.ArrayList<>(requests.size());

        // Validate duplicate partner codes within the same batch
        Set<String> seenCodes = new java.util.HashSet<>();
        for (int i = 0; i < requests.size(); i++) {
            DeliveryPartnerRequest req = requests.get(i);
            String code = (req.getPartnerCode() != null ? req.getPartnerCode().trim() : "").toUpperCase(Locale.ROOT);
            if (code.isBlank()) {
                throw new IllegalArgumentException("Partner code at index " + i + " is required");
            }
            if (!seenCodes.add(code)) {
                throw new IllegalArgumentException("Duplicate partner code within batch: " + code);
            }
        }

        for (int i = 0; i < requests.size(); i++) {
            DeliveryPartnerRequest req = requests.get(i);
            String code = req.getPartnerCode().trim().toUpperCase(Locale.ROOT);

            DeliveryPartner partner = deliveryPartnerRepository.findByPartnerCodeAndOrganizationId(code, orgId)
                    .orElseGet(() -> {
                        DeliveryPartner newPartner = new DeliveryPartner();
                        newPartner.setOrganizationId(orgId);
                        newPartner.setPartnerCode(code);
                        return newPartner;
                    });

            partner.setName(req.getName().trim());
            partner.setContactEmail(trimOrNull(req.getContactEmail()));
            partner.setContactPhone(trimOrNull(req.getContactPhone()));
            partner.setServiceTier(parseTier(req.getServiceTier()));
            if (req.getActive() != null) {
                partner.setActive(req.getActive());
            }
            partner = deliveryPartnerRepository.saveAndFlush(partner);

            recordAudit(String.valueOf(partner.getId()),
                    partner.getId() == null ? "DELIVERY_PARTNER_CREATED" : "DELIVERY_PARTNER_UPDATED",
                    null, partner.getVersion(), null, snapshot(partner),
                    "imported partner " + partner.getPartnerCode(),
                    partner.getPartnerCode(), "Bulk imported partner: " + partner.getName());
            results.add(toDto(partner));
        }

        return results;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DeliveryPartnerDto update(Long id, DeliveryPartnerRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        DeliveryPartner partner = deliveryPartnerRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery partner not found: " + id));
        if (request.getVersion() != null && !request.getVersion().equals(partner.getVersion())) {
            throw new StaleStateConflictException(
                    "Delivery partner " + partner.getPartnerCode() + " was modified concurrently",
                    partner.getVersion());
        }

        Long prevVersion = partner.getVersion();
        Map<String, Object> prevState = snapshot(partner);

        String nextCode = request.getPartnerCode().trim().toUpperCase(Locale.ROOT);
        if (!nextCode.equalsIgnoreCase(partner.getPartnerCode())
                && deliveryPartnerRepository.existsByPartnerCodeAndOrganizationId(nextCode, orgId)) {
            throw new IllegalArgumentException("Delivery partner code already exists: " + nextCode);
        }

        partner.setPartnerCode(nextCode);
        partner.setName(request.getName().trim());
        partner.setContactEmail(trimOrNull(request.getContactEmail()));
        partner.setContactPhone(trimOrNull(request.getContactPhone()));
        partner.setServiceTier(parseTier(request.getServiceTier()));
        if (request.getActive() != null) {
            partner.setActive(request.getActive());
        }
        partner = deliveryPartnerRepository.saveAndFlush(partner);

        recordAudit(String.valueOf(partner.getId()), "DELIVERY_PARTNER_UPDATED", prevVersion, partner.getVersion(),
                prevState, snapshot(partner), "updated partner " + partner.getPartnerCode(),
                partner.getPartnerCode(), "Delivery partner updated: " + partner.getName());
        return toDto(partner);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id, Long expectedVersion) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        DeliveryPartner partner = deliveryPartnerRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery partner not found: " + id));
        if (expectedVersion != null && !expectedVersion.equals(partner.getVersion())) {
            throw new StaleStateConflictException(
                    "Delivery partner " + partner.getPartnerCode() + " was modified concurrently",
                    partner.getVersion());
        }
        Long prevVersion = partner.getVersion();
        Map<String, Object> prevState = snapshot(partner);
        String code = partner.getPartnerCode();
        deliveryPartnerRepository.delete(partner);
        deliveryPartnerRepository.flush();

        recordAudit(String.valueOf(id), "DELIVERY_PARTNER_DELETED", prevVersion, null,
                prevState, null, "deleted partner " + code, code, "Delivery partner removed: " + code);
    }

    private DeliveryPartner.ServiceTier parseTier(String tier) {
        if (tier == null || tier.isBlank()) {
            return DeliveryPartner.ServiceTier.STANDARD;
        }
        return DeliveryPartner.ServiceTier.valueOf(tier.trim().toUpperCase(Locale.ROOT));
    }

    private String trimOrNull(String val) {
        return val != null && !val.isBlank() ? val.trim() : null;
    }

    private Map<String, Object> snapshot(DeliveryPartner p) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("partnerCode", p.getPartnerCode());
        map.put("name", p.getName());
        map.put("serviceTier", p.getServiceTier() != null ? p.getServiceTier().name() : null);
        map.put("active", p.getActive());
        return map;
    }

    private void recordAudit(String entityId, String action, Long prevVer, Long newVer,
                             Object prevState, Object newState, String delta, String ref, String summary) {
        if (operationalAuditService != null) {
            operationalAuditService.recordOperation(
                    "DELIVERY_PARTNER", entityId, action, prevVer, newVer,
                    prevState, newState, delta, ref, summary);
        }
    }

    private DeliveryPartnerDto toDto(DeliveryPartner p) {
        DeliveryPartnerDto dto = new DeliveryPartnerDto();
        dto.setId(p.getId());
        dto.setVersion(p.getVersion());
        dto.setPartnerCode(p.getPartnerCode());
        dto.setName(p.getName());
        dto.setContactEmail(p.getContactEmail());
        dto.setContactPhone(p.getContactPhone());
        dto.setServiceTier(p.getServiceTier() != null ? p.getServiceTier().name() : null);
        dto.setActive(p.getActive());
        return dto;
    }
}
