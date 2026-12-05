package com.example.demo.repository;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.InventoryItem.Category;
import com.example.demo.entity.InventoryItem.StockStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface InventoryItemRepository extends JpaRepository<InventoryItem, Long> {

    boolean existsBySku(String sku);

    Optional<InventoryItem> findBySkuIgnoreCaseAndWarehouseCodeIgnoreCase(String sku, String warehouseCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InventoryItem i WHERE i.id = :id")
    Optional<InventoryItem> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InventoryItem i WHERE i.id IN :ids ORDER BY i.id ASC")
    List<InventoryItem> findByIdsForUpdate(@Param("ids") List<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InventoryItem i WHERE i.sku = :sku")
    Optional<InventoryItem> findBySkuForUpdate(@Param("sku") String sku);

    Page<InventoryItem> findByCategory(Category category, Pageable pageable);

    List<InventoryItem> findByCategory(Category category);

    Page<InventoryItem> findByStockStatus(StockStatus stockStatus, Pageable pageable);

    List<InventoryItem> findByStockStatus(StockStatus stockStatus);

    long countByStockStatus(StockStatus stockStatus);

    @Query("SELECT i FROM InventoryItem i WHERE LOWER(i.sku) LIKE LOWER(CONCAT('%', :keyword, '%')) "
           + "OR LOWER(i.name) LIKE LOWER(CONCAT('%', :keyword, '%')) "
           + "OR LOWER(i.warehouse) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<InventoryItem> searchByKeyword(@Param("keyword") String keyword, Pageable pageable);
}
