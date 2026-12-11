package com.example.demo.service;

import com.example.demo.dto.InventoryItemDto;
import com.example.demo.dto.InventoryItemCreateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.InventoryItem.Category;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.InventoryItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock private InventoryItemRepository inventoryRepository;
    @Mock private ModelMapper modelMapper;
    @InjectMocks private InventoryService inventoryService;

    private InventoryItem item;

    @BeforeEach
    void setUp() {
        item = new InventoryItem("SKU-001", "iPhone", Category.ELECTRONICS, 100,
            new BigDecimal("999.00"), "Chennai DC", "Zone A-1");
        item.setId(1L);
    }

    @Test
    void create_item_success() {
        InventoryItemCreateRequest req = new InventoryItemCreateRequest();
        req.setSku("SKU-001");
        req.setName("iPhone");
        req.setVariant("128GB");
        req.setBrand("Apple");
        req.setCategory("ELECTRONICS");
        req.setStock(100);
        req.setPrice(new BigDecimal("999.00"));
        req.setWarehouse("Chennai DC");
        req.setLocation("Zone A-1");

        when(inventoryRepository.existsBySkuAndOrganizationId("SKU-001", "DEFAULT")).thenReturn(false);
        when(inventoryRepository.save(any(InventoryItem.class))).thenReturn(item);
        when(modelMapper.map(item, InventoryItemDto.class)).thenReturn(new InventoryItemDto());

        InventoryItemDto result = inventoryService.create(req);
        assertNotNull(result);
    }

    @Test
    void create_duplicateSku_throws() {
        InventoryItemCreateRequest req = new InventoryItemCreateRequest();
        req.setSku("SKU-001");
        when(inventoryRepository.existsBySkuAndOrganizationId("SKU-001", "DEFAULT")).thenReturn(true);
        assertThrows(IllegalArgumentException.class, () -> inventoryService.create(req));
    }

    @Test
    void updateStock_success() {
        when(inventoryRepository.findByIdAndOrganizationIdForUpdate(1L, "DEFAULT")).thenReturn(Optional.of(item));
        when(inventoryRepository.save(any())).thenReturn(item);
        when(modelMapper.map(item, InventoryItemDto.class)).thenReturn(new InventoryItemDto());

        InventoryItemDto result = inventoryService.updateStock(1L, 50);
        assertNotNull(result);
    }

    @Test
    void deductStock_preventsNegativeStock() {
        when(inventoryRepository.findByIdAndOrganizationIdForUpdate(1L, "DEFAULT")).thenReturn(Optional.of(item));
        assertThrows(IllegalArgumentException.class, () -> inventoryService.deductStock(1L, 101));
        verify(inventoryRepository, never()).save(any());
    }

    @Test
    void findById_notFound_throws() {
        when(inventoryRepository.findByIdAndOrganizationId(99L, "DEFAULT")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> inventoryService.findById(99L));
    }

    @Test
    void findAll_returnsPage() {
        Page<InventoryItem> page = new PageImpl<>(List.of(item));
        when(inventoryRepository.findByOrganizationId(eq("DEFAULT"), any(Pageable.class))).thenReturn(page);
        when(modelMapper.map(item, InventoryItemDto.class)).thenReturn(new InventoryItemDto());

        PageResponse<InventoryItemDto> result = inventoryService.findAll(0, 20, "createdAt", "desc");
        assertEquals(1, result.getContent().size());
    }
}
