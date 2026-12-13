package com.example.demo.service;

import com.example.demo.dto.InventoryItemCreateRequest;
import com.example.demo.dto.InventoryItemDto;
import com.example.demo.dto.InventoryItemUpdateRequest;
import com.example.demo.dto.OrderItemRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.InventoryItem.Category;
import com.example.demo.entity.InventoryItem.StockStatus;
import com.example.demo.exception.InsufficientStockException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.exception.StaleStateConflictException;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.security.AuditHmacService;
import com.example.demo.security.SortAllowListValidator;
import com.example.demo.security.TenantContext;
import com.example.demo.websocket.RedisWebSocketBridge;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    public static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "sku", "name", "category", "stock", "availableQuantity", "reservedQuantity",
            "price", "stockStatus", "createdAt", "updatedAt"
    );

    private final InventoryItemRepository inventoryRepository;
    private final ModelMapper modelMapper;
    private OperationalAuditService operationalAuditService;
    private RedisWebSocketBridge webSocketBridge;

    @Autowired
    public InventoryService(InventoryItemRepository inventoryRepository, ModelMapper modelMapper) {
        this.inventoryRepository = inventoryRepository;
        this.modelMapper = modelMapper;
    }

    @Autowired(required = false)
    public void setOperationalAuditService(OperationalAuditService operationalAuditService) {
        this.operationalAuditService = operationalAuditService;
    }

    @Autowired(required = false)
    public void setWebSocketBridge(RedisWebSocketBridge webSocketBridge) {
        this.webSocketBridge = webSocketBridge;
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> findAll(int page, int size, String sort, String dir) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Sort sortObj = SortAllowListValidator.buildSort(sort, dir, ALLOWED_SORT_FIELDS, "createdAt");
        Pageable pageable = PageRequest.of(page, cappedSize, sortObj);
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Page<InventoryItem> items = inventoryRepository.findByOrganizationId(orgId, pageable);
        return mapPage(items);
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> search(String keyword, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Page<InventoryItem> items = inventoryRepository.searchByKeywordAndOrganizationId(
                AuditHmacService.escapeLikeWildcards(keyword), orgId, pageable);
        return mapPage(items);
    }

    @Transactional(readOnly = true)
    public InventoryItemDto findById(Long id) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        InventoryItem item = inventoryRepository.findByIdAndOrganizationId(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        return toDto(item);
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> findByCategory(String category, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Category c = Category.valueOf(category.toUpperCase());
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Page<InventoryItem> items = inventoryRepository.findByOrganizationIdAndCategory(orgId, c, pageable);
        return mapPage(items);
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> findByStockStatus(String stockStatus, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        StockStatus s = StockStatus.valueOf(stockStatus.toUpperCase());
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Page<InventoryItem> items = inventoryRepository.findByOrganizationIdAndStockStatus(orgId, s, pageable);
        return mapPage(items);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryItemDto create(InventoryItemCreateRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        if (inventoryRepository.existsBySkuAndOrganizationId(request.getSku(), orgId)) {
            throw new IllegalArgumentException("SKU already exists: " + request.getSku());
        }
        if (request.getStock() == null || request.getStock() < 0) {
            throw new IllegalArgumentException("Stock must be non-negative");
        }
        InventoryItem item = new InventoryItem(request.getSku(), request.getName(),
                Category.valueOf(request.getCategory().toUpperCase()), request.getStock(),
                request.getPrice(), request.getWarehouse(), request.getLocation());
        item.setOrganizationId(orgId);
        item.setVariant(request.getVariant());
        item.setBrand(request.getBrand());
        item = inventoryRepository.save(item);
        inventoryRepository.flush();

        recordOperation(
                String.valueOf(item.getId()),
                "STOCK_ADJUSTED",
                null,
                item.getVersion(),
                null,
                snapshot(item),
                "available: 0 -> " + item.getAvailableQuantity() + ", reserved: 0 -> 0",
                item.getSku(),
                "Inventory item created: " + item.getSku() + " (available=" + item.getAvailableQuantity() + ")"
        );
        publishCatalogEvent(item, "CATALOG_ITEM_CREATED");
        return toDto(item);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryItemDto updateItem(Long id, InventoryItemUpdateRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        InventoryItem item = inventoryRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        assertExpectedVersion(item, request.getVersion());

        Long prevVersion = item.getVersion();
        Map<String, Object> prevState = snapshot(item);
        int prevAvail = safeInt(item.getAvailableQuantity());

        if (request.getSku() != null && !request.getSku().isBlank()) {
            String nextSku = request.getSku().trim();
            if (!nextSku.equalsIgnoreCase(item.getSku())
                    && inventoryRepository.existsBySkuAndOrganizationId(nextSku, orgId)) {
                throw new IllegalArgumentException("SKU already exists: " + nextSku);
            }
            item.setSku(nextSku);
        }
        if (request.getName() != null && !request.getName().isBlank()) {
            item.setName(request.getName().trim());
        }
        if (request.getPrice() != null) {
            item.setPrice(request.getPrice());
        }
        if (request.getWarehouse() != null && !request.getWarehouse().isBlank()) {
            item.setWarehouse(request.getWarehouse().trim());
        }
        if (request.getLocation() != null && !request.getLocation().isBlank()) {
            item.setLocation(request.getLocation().trim());
        }
        if (request.getStock() != null) {
            if (request.getStock() < 0) {
                throw new IllegalArgumentException("Stock cannot be negative");
            }
            item.adjustAvailableStock(request.getStock());
        }

        item = inventoryRepository.save(item);
        inventoryRepository.flush();

        recordOperation(
                String.valueOf(item.getId()),
                "STOCK_ADJUSTED",
                prevVersion,
                item.getVersion(),
                prevState,
                snapshot(item),
                "updated item " + item.getSku() + " (available: " + prevAvail + " -> " + item.getAvailableQuantity() + ")",
                item.getSku(),
                "Updated inventory item " + item.getSku()
        );
        publishCatalogEvent(item, "CATALOG_ITEM_UPDATED");
        return toDto(item);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryItemDto updateStock(Long id, Integer stock) {
        return updateStock(id, stock, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryItemDto updateStock(Long id, Integer stock, Long expectedVersion) {
        if (stock == null || stock < 0) {
            throw new IllegalArgumentException("Stock cannot be negative");
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        InventoryItem item = inventoryRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        assertExpectedVersion(item, expectedVersion);

        Long prevVersion = item.getVersion();
        Map<String, Object> prevState = snapshot(item);
        int prevAvail = safeInt(item.getAvailableQuantity());
        int prevReserved = safeInt(item.getReservedQuantity());

        item.adjustAvailableStock(stock);
        item = inventoryRepository.save(item);
        inventoryRepository.flush();

        recordOperation(
                String.valueOf(item.getId()),
                "STOCK_ADJUSTED",
                prevVersion,
                item.getVersion(),
                prevState,
                snapshot(item),
                "available: " + prevAvail + " -> " + item.getAvailableQuantity()
                        + ", reserved: " + prevReserved + " -> " + item.getReservedQuantity(),
                item.getSku(),
                "Available stock for " + item.getSku() + " set from " + prevAvail + " to " + item.getAvailableQuantity()
        );
        publishCatalogEvent(item, "CATALOG_STOCK_UPDATED");
        return toDto(item);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryItemDto deductStock(Long id, int quantity) {
        return deductStock(id, quantity, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryItemDto deductStock(Long id, int quantity, Long expectedVersion) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Deduction quantity must be positive");
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        InventoryItem item = inventoryRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        assertExpectedVersion(item, expectedVersion);

        Long prevVersion = item.getVersion();
        Map<String, Object> prevState = snapshot(item);
        int currentAvail = safeInt(item.getAvailableQuantity());
        int currentReserved = safeInt(item.getReservedQuantity());
        if (currentAvail < quantity) {
            throw new InsufficientStockException(item.getSku(), currentAvail, quantity);
        }

        item.adjustAvailableStock(currentAvail - quantity);
        item = inventoryRepository.save(item);
        inventoryRepository.flush();

        recordOperation(
                String.valueOf(item.getId()),
                "STOCK_ADJUSTED",
                prevVersion,
                item.getVersion(),
                prevState,
                snapshot(item),
                "available: " + currentAvail + " -> " + item.getAvailableQuantity()
                        + ", reserved: " + currentReserved + " -> " + item.getReservedQuantity(),
                item.getSku(),
                "Deducted " + quantity + " units from " + item.getSku()
                        + " (available=" + item.getAvailableQuantity() + ")"
        );
        publishCatalogEvent(item, "CATALOG_STOCK_UPDATED");
        return toDto(item);
    }

    /**
     * Deterministically locks all referenced SKUs (ORDER BY id ASC) and atomically moves
     * requested quantities from availableQuantity to reservedQuantity.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<Long, InventoryItem> reserveStockBatch(List<OrderItemRequest> requests, String referenceCode) {
        return reserveStockBatch(requests, referenceCode, TenantContext.resolveCurrentOrganizationId());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<Long, InventoryItem> reserveStockBatch(List<OrderItemRequest> requests,
                                                       String referenceCode,
                                                       String organizationId) {
        if (requests == null || requests.isEmpty()) {
            return Map.of();
        }
        String orgId = TenantContext.normalizeOrganizationId(organizationId);
        Map<Long, Integer> aggregated = new LinkedHashMap<>();
        for (OrderItemRequest req : requests) {
            if (req.getInventoryItemId() == null || req.getQuantity() == null || req.getQuantity() <= 0) {
                throw new IllegalArgumentException("Order item must specify valid inventoryItemId and positive quantity");
            }
            aggregated.merge(req.getInventoryItemId(), req.getQuantity(), Integer::sum);
        }

        List<Long> sortedIds = aggregated.keySet().stream().sorted().toList();
        Map<Long, InventoryItem> locked = lockSorted(sortedIds, orgId);

        List<InventoryItem> modified = new ArrayList<>();
        Map<Long, Long> prevVersions = new LinkedHashMap<>();
        Map<Long, Map<String, Object>> prevStates = new LinkedHashMap<>();
        Map<Long, int[]> prevQuantities = new LinkedHashMap<>();

        for (Long itemId : sortedIds) {
            InventoryItem item = locked.get(itemId);
            int qty = aggregated.get(itemId);
            prevVersions.put(itemId, item.getVersion());
            prevStates.put(itemId, snapshot(item));
            prevQuantities.put(itemId, new int[]{safeInt(item.getAvailableQuantity()), safeInt(item.getReservedQuantity())});

            item.reserve(qty);
            InventoryItem saved = inventoryRepository.save(item);
            modified.add(saved);
            locked.put(itemId, saved);
        }
        inventoryRepository.flush();

        for (InventoryItem saved : modified) {
            Long itemId = saved.getId();
            int[] prevQ = prevQuantities.get(itemId);
            recordOperation(
                    String.valueOf(itemId),
                    "STOCK_RESERVED",
                    prevVersions.get(itemId),
                    saved.getVersion(),
                    prevStates.get(itemId),
                    snapshot(saved),
                    "available: " + prevQ[0] + " -> " + saved.getAvailableQuantity()
                            + ", reserved: " + prevQ[1] + " -> " + saved.getReservedQuantity(),
                    referenceCode,
                    "Reserved " + aggregated.get(itemId) + " unit(s) of " + saved.getSku()
                            + " for " + referenceCode
            );
            publishCatalogEvent(saved, "CATALOG_STOCK_RESERVED");
        }
        return locked;
    }

    /**
     * Commits previously reserved stock upon dispatch/delivery (decrements reservedQuantity only).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void commitReservedBatch(Map<Long, Integer> itemQuantities, String referenceCode) {
        commitReservedBatch(itemQuantities, referenceCode, TenantContext.resolveCurrentOrganizationId());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void commitReservedBatch(Map<Long, Integer> itemQuantities, String referenceCode, String organizationId) {
        if (itemQuantities == null || itemQuantities.isEmpty()) {
            return;
        }
        String orgId = TenantContext.normalizeOrganizationId(organizationId);
        List<Long> sortedIds = itemQuantities.keySet().stream().sorted().toList();
        Map<Long, InventoryItem> locked = lockSorted(sortedIds, orgId);

        for (Long itemId : sortedIds) {
            InventoryItem item = locked.get(itemId);
            int qty = itemQuantities.get(itemId);
            Long prevVersion = item.getVersion();
            Map<String, Object> prevState = snapshot(item);
            int prevAvail = safeInt(item.getAvailableQuantity());
            int prevReserved = safeInt(item.getReservedQuantity());

            item.commitReserved(qty);
            InventoryItem saved = inventoryRepository.save(item);
            inventoryRepository.flush();

            recordOperation(
                    String.valueOf(saved.getId()),
                    "STOCK_COMMITTED",
                    prevVersion,
                    saved.getVersion(),
                    prevState,
                    snapshot(saved),
                    "available: " + prevAvail + " -> " + saved.getAvailableQuantity()
                            + ", reserved: " + prevReserved + " -> " + saved.getReservedQuantity(),
                    referenceCode,
                    "Committed " + qty + " reserved unit(s) of " + saved.getSku()
                            + " for " + referenceCode
            );
        }
    }

    /**
     * Releases previously reserved stock upon cancellation/deletion back into availableQuantity.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void releaseReservedBatch(Map<Long, Integer> itemQuantities, String referenceCode) {
        releaseReservedBatch(itemQuantities, referenceCode, TenantContext.resolveCurrentOrganizationId());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void releaseReservedBatch(Map<Long, Integer> itemQuantities, String referenceCode, String organizationId) {
        if (itemQuantities == null || itemQuantities.isEmpty()) {
            return;
        }
        String orgId = TenantContext.normalizeOrganizationId(organizationId);
        List<Long> sortedIds = itemQuantities.keySet().stream().sorted().toList();
        Map<Long, InventoryItem> locked = lockSorted(sortedIds, orgId);

        for (Long itemId : sortedIds) {
            InventoryItem item = locked.get(itemId);
            int qty = itemQuantities.get(itemId);
            Long prevVersion = item.getVersion();
            Map<String, Object> prevState = snapshot(item);
            int prevAvail = safeInt(item.getAvailableQuantity());
            int prevReserved = safeInt(item.getReservedQuantity());

            item.releaseReserved(qty);
            InventoryItem saved = inventoryRepository.save(item);
            inventoryRepository.flush();

            recordOperation(
                    String.valueOf(saved.getId()),
                    "STOCK_RELEASED",
                    prevVersion,
                    saved.getVersion(),
                    prevState,
                    snapshot(saved),
                    "available: " + prevAvail + " -> " + saved.getAvailableQuantity()
                            + ", reserved: " + prevReserved + " -> " + saved.getReservedQuantity(),
                    referenceCode,
                    "Released " + qty + " reserved unit(s) of " + saved.getSku()
                            + " back to available stock for " + referenceCode
            );
            publishCatalogEvent(saved, "CATALOG_STOCK_RELEASED");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void restoreCommittedBatch(Map<Long, Integer> itemQuantities, String referenceCode, String organizationId) {
        if (itemQuantities == null || itemQuantities.isEmpty()) {
            return;
        }
        String orgId = TenantContext.normalizeOrganizationId(organizationId);
        List<Long> sortedIds = itemQuantities.keySet().stream().sorted().toList();
        Map<Long, InventoryItem> locked = lockSorted(sortedIds, orgId);

        for (Long itemId : sortedIds) {
            InventoryItem item = locked.get(itemId);
            int qty = itemQuantities.get(itemId);
            Long prevVersion = item.getVersion();
            Map<String, Object> prevState = snapshot(item);
            int prevAvail = safeInt(item.getAvailableQuantity());
            int prevReserved = safeInt(item.getReservedQuantity());

            item.restoreCommitted(qty);
            InventoryItem saved = inventoryRepository.save(item);
            inventoryRepository.flush();

            recordOperation(
                    String.valueOf(saved.getId()),
                    "STOCK_RESTORED",
                    prevVersion,
                    saved.getVersion(),
                    prevState,
                    snapshot(saved),
                    "available: " + prevAvail + " -> " + saved.getAvailableQuantity()
                            + ", reserved: " + prevReserved + " -> " + saved.getReservedQuantity(),
                    referenceCode,
                    "Restored " + qty + " committed unit(s) of " + saved.getSku()
                            + " back to available stock for cancelled " + referenceCode
            );
            publishCatalogEvent(saved, "CATALOG_STOCK_RESTORED");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id) {
        delete(id, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id, Long expectedVersion) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        InventoryItem item = inventoryRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        assertExpectedVersion(item, expectedVersion);
        if (safeInt(item.getReservedQuantity()) > 0) {
            throw new IllegalStateException("Cannot delete SKU " + item.getSku()
                    + " while reservedQuantity=" + item.getReservedQuantity());
        }
        Long prevVersion = item.getVersion();
        Map<String, Object> prevState = snapshot(item);
        String sku = item.getSku();

        inventoryRepository.delete(item);
        inventoryRepository.flush();

        recordOperation(
                String.valueOf(id),
                "STOCK_ADJUSTED",
                prevVersion,
                null,
                prevState,
                null,
                "deleted SKU " + sku,
                sku,
                "Inventory item deleted: " + sku
        );
        publishCatalogDeleted(item);
    }

    private void publishCatalogEvent(InventoryItem item, String eventType) {
        if (webSocketBridge == null || item == null) {
            return;
        }
        String orgId = TenantContext.normalizeOrganizationId(item.getOrganizationId());
        int avail = safeInt(item.getAvailableQuantity());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", eventType);
        payload.put("itemId", item.getId());
        payload.put("sku", item.getSku());
        payload.put("name", item.getName());
        payload.put("availableQuantity", avail);
        payload.put("inStock", avail > 0);
        payload.put("stockStatus", item.getStockStatus() != null ? item.getStockStatus().name() : null);
        payload.put("organizationId", orgId);
        payload.put("timestamp", Instant.now().toString());
        webSocketBridge.broadcastToOrganization(orgId, "/topic/org/" + orgId + "/catalog", payload);
    }

    private void publishCatalogDeleted(InventoryItem item) {
        if (webSocketBridge == null || item == null) {
            return;
        }
        String orgId = TenantContext.normalizeOrganizationId(item.getOrganizationId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "CATALOG_ITEM_DELETED");
        payload.put("itemId", item.getId());
        payload.put("sku", item.getSku());
        payload.put("organizationId", orgId);
        payload.put("timestamp", Instant.now().toString());
        webSocketBridge.broadcastToOrganization(orgId, "/topic/org/" + orgId + "/catalog", payload);
    }

    private Map<Long, InventoryItem> lockSorted(List<Long> sortedIds, String orgId) {
        List<InventoryItem> items = inventoryRepository.findByIdsAndOrganizationIdForUpdate(sortedIds, orgId);
        Map<Long, InventoryItem> map = items.stream()
                .sorted(Comparator.comparing(InventoryItem::getId))
                .collect(Collectors.toMap(InventoryItem::getId, i -> i, (a, b) -> a, LinkedHashMap::new));
        for (Long id : sortedIds) {
            if (!map.containsKey(id)) {
                throw new ResourceNotFoundException("Inventory item not found: " + id);
            }
        }
        return map;
    }

    private void assertExpectedVersion(InventoryItem item, Long expectedVersion) {
        if (expectedVersion != null && !expectedVersion.equals(item.getVersion())) {
            throw new StaleStateConflictException(
                    "Inventory item " + item.getSku() + " was modified concurrently (expected v"
                            + expectedVersion + ", current v" + item.getVersion() + ")",
                    item.getVersion());
        }
    }

    private Map<String, Object> snapshot(InventoryItem item) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("sku", item.getSku());
        map.put("availableQuantity", safeInt(item.getAvailableQuantity()));
        map.put("reservedQuantity", safeInt(item.getReservedQuantity()));
        map.put("stock", safeInt(item.getStock()));
        map.put("stockStatus", item.getStockStatus() != null ? item.getStockStatus().name() : null);
        return map;
    }

    private int safeInt(Integer value) {
        return value != null ? value : 0;
    }

    private void recordOperation(String entityId,
                                 String action,
                                 Long previousVersion,
                                 Long newVersion,
                                 Object previousState,
                                 Object newState,
                                 String deltaSummary,
                                 String referenceCode,
                                 String summary) {
        if (operationalAuditService != null) {
            operationalAuditService.recordOperation(
                    "INVENTORY", entityId, action, previousVersion, newVersion,
                    previousState, newState, deltaSummary, referenceCode, summary);
        }
    }

    private InventoryItemDto toDto(InventoryItem item) {
        InventoryItemDto dto = modelMapper.map(item, InventoryItemDto.class);
        if (dto.getAvailableQuantity() == null) {
            dto.setAvailableQuantity(safeInt(item.getAvailableQuantity()));
        }
        if (dto.getReservedQuantity() == null) {
            dto.setReservedQuantity(safeInt(item.getReservedQuantity()));
        }
        if (dto.getVersion() == null) {
            dto.setVersion(item.getVersion());
        }
        return dto;
    }

    private PageResponse<InventoryItemDto> mapPage(Page<InventoryItem> page) {
        List<InventoryItemDto> content = page.getContent().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }
}
