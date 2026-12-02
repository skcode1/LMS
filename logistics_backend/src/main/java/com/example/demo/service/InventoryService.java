package com.example.demo.service;

import com.example.demo.dto.InventoryItemDto;
import com.example.demo.dto.InventoryItemCreateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.InventoryItem.Category;
import com.example.demo.entity.InventoryItem.StockStatus;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.exception.ResourceNotFoundException;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService {

    private final InventoryItemRepository inventoryRepository;
    private final ModelMapper modelMapper;

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> findAll(int page, int size, String sort, String dir) {
        Sort sortObj = Sort.by(Sort.Order.by(sort != null ? sort : "createdAt"));
        if ("desc".equalsIgnoreCase(dir)) {
            sortObj = sortObj.descending();
        }
        Pageable pageable = PageRequest.of(page, size, sortObj);
        Page<InventoryItem> items = inventoryRepository.findAll(pageable);
        return mapPage(items);
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> search(String keyword, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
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
        Category c = Category.valueOf(category.toUpperCase());
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<InventoryItem> items = inventoryRepository.findByCategory(c, pageable);
        return mapPage(items);
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryItemDto> findByStockStatus(String stockStatus, int page, int size) {
        StockStatus s = StockStatus.valueOf(stockStatus.toUpperCase());
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<InventoryItem> items = inventoryRepository.findByStockStatus(s, pageable);
        return mapPage(items);
    }

    @Transactional
    public InventoryItemDto create(InventoryItemCreateRequest request) {
        if (inventoryRepository.existsBySku(request.getSku())) {
            throw new IllegalArgumentException("SKU already exists: " + request.getSku());
        }
        InventoryItem item = new InventoryItem(request.getSku(), request.getName(),
                Category.valueOf(request.getCategory().toUpperCase()), request.getStock(),
                request.getPrice(), request.getWarehouse(), request.getLocation());
        item.setVariant(request.getVariant());
        item.setBrand(request.getBrand());
        item = inventoryRepository.save(item);
        return toDto(item);
    }

    @Transactional
    public InventoryItemDto updateStock(Long id, Integer stock) {
        InventoryItem item = inventoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item not found: " + id));
        item.setStock(stock);
        item = inventoryRepository.save(item);
        return toDto(item);
    }

    @Transactional
    public void delete(Long id) {
        if (!inventoryRepository.existsById(id)) {
            throw new ResourceNotFoundException("Inventory item not found: " + id);
        }
        inventoryRepository.deleteById(id);
    }

    private InventoryItemDto toDto(InventoryItem item) {
        InventoryItemDto dto = modelMapper.map(item, InventoryItemDto.class);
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
