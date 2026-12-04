package com.example.demo.service;

import com.example.demo.dto.InventoryItemCreateRequest;
import com.example.demo.dto.InventoryItemDto;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.InventoryItem.Category;
import com.example.demo.entity.InventoryItem.StockStatus;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.security.SortAllowListValidator;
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
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    public static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "sku", "name", "category", "stock", "price", "stockStatus", "createdAt", "updatedAt"
    );

    private final InventoryItemRepository inventoryRepository;
    private final ModelMapper modelMapper;
    private OperationalAuditService operationalAuditService;

    @Autowired
    public InventoryService(InventoryItemRepository inventoryRepository, ModelMapper modelMapper) {
        this.inventoryRepository = inventoryRepository;
        this.modelMapper = modelMapper;
    }

    @Autowired(required = false)
    public void setOperationalAuditService(OperationalAuditService operationalAuditService) {
        this.operationalAuditService = operationalAuditService;
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> findAll(int page, int size, String sort, String dir) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Sort sortObj = SortAllowListValidator.buildSort(sort, dir, ALLOWED_SORT_FIELDS, "createdAt");
        Pageable pageable = PageRequest.of(page, cappedSize, sortObj);
        Page<InventoryItem> items = inventoryRepository.findAll(pageable);
        return mapPage(items);
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> search(String keyword, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        Page<InventoryItem> items = inventoryRepository.searchByKeyword(keyword, pageable);
        return mapPage(items);
    }

    @Transactional(readOnly = true)
    public InventoryItemDto findById(Long id) {
        InventoryItem item = inventoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        return toDto(item);
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> findByCategory(String category, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Category c = Category.valueOf(category.toUpperCase());
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        Page<InventoryItem> items = inventoryRepository.findByCategory(c, pageable);
        return mapPage(items);
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> findByStockStatus(String stockStatus, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        StockStatus s = StockStatus.valueOf(stockStatus.toUpperCase());
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        Page<InventoryItem> items = inventoryRepository.findByStockStatus(s, pageable);
        return mapPage(items);
    }

    @Transactional
    public InventoryItemDto create(InventoryItemCreateRequest request) {
        if (inventoryRepository.existsBySku(request.getSku())) {
            throw new IllegalArgumentException("SKU already exists: " + request.getSku());
        }
        if (request.getStock() == null || request.getStock() < 0) {
            throw new IllegalArgumentException("Stock must be non-negative");
        }
        InventoryItem item = new InventoryItem(request.getSku(), request.getName(),
                Category.valueOf(request.getCategory().toUpperCase()), request.getStock(),
                request.getPrice(), request.getWarehouse(), request.getLocation());
        item.setVariant(request.getVariant());
        item.setBrand(request.getBrand());
        item = inventoryRepository.save(item);

        recordAudit(
                String.valueOf(item.getId()),
                "CREATED",
                null,
                Map.of("sku", item.getSku(), "stock", item.getStock()),
                "Inventory item created: " + item.getSku() + " (stock=" + item.getStock() + ")"
        );
        return toDto(item);
    }

    @Transactional
    public InventoryItemDto updateStock(Long id, Integer stock) {
        if (stock == null || stock < 0) {
            throw new IllegalArgumentException("Stock cannot be negative");
        }
        InventoryItem item = inventoryRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        Integer prevStock = item.getStock();
        item.setStock(stock);
        item = inventoryRepository.save(item);

        recordAudit(
                String.valueOf(item.getId()),
                "STOCK_ADJUSTED",
                Map.of("stock", prevStock),
                Map.of("stock", item.getStock()),
                "Stock for " + item.getSku() + " set from " + prevStock + " to " + item.getStock()
        );
        return toDto(item);
    }

    @Transactional
    public InventoryItemDto deductStock(Long id, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Deduction quantity must be positive");
        }
        InventoryItem item = inventoryRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        int current = item.getStock() != null ? item.getStock() : 0;
        if (current < quantity) {
            throw new IllegalArgumentException("Insufficient stock for SKU " + item.getSku()
                    + ": available=" + current + ", requested=" + quantity);
        }
        item.setStock(current - quantity);
        item = inventoryRepository.save(item);

        recordAudit(
                String.valueOf(item.getId()),
                "STOCK_ADJUSTED",
                Map.of("stock", current),
                Map.of("stock", item.getStock()),
                "Deducted " + quantity + " units from " + item.getSku() + " (remaining=" + item.getStock() + ")"
        );
        return toDto(item);
    }

    @Transactional
    public void delete(Long id) {
        if (!inventoryRepository.existsById(id)) {
            throw new ResourceNotFoundException("Inventory item not found: " + id);
        }
        inventoryRepository.deleteById(id);
    }

    private void recordAudit(String entityId, String action, Object previousState, Object newState, String summary) {
        if (operationalAuditService != null) {
            operationalAuditService.record("INVENTORY", entityId, action, previousState, newState, summary);
        }
    }

    private InventoryItemDto toDto(InventoryItem item) {
        return modelMapper.map(item, InventoryItemDto.class);
    }

    private PageResponse<InventoryItemDto> mapPage(Page<InventoryItem> page) {
        List<InventoryItemDto> content = page.getContent().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }
}
