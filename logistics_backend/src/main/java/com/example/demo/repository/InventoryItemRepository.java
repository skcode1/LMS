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

    List<InventoryItem> findByOrganizationId(String organizationId);

    Page<InventoryItem> findByOrganizationId(String organizationId, Pageable pageable);

    Optional<InventoryItem> findByIdAndOrganizationId(Long id, String organizationId);

    boolean existsBySkuAndOrganizationId(String sku, String organizationId);

    Optional<InventoryItem> findBySkuIgnoreCaseAndWarehouseCodeIgnoreCaseAndOrganizationId(
            String sku, String warehouseCode, String organizationId);

    Optional<InventoryItem> findFirstBySkuIgnoreCaseAndOrganizationId(String sku, String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InventoryItem i WHERE LOWER(i.sku) = LOWER(:sku) AND i.organizationId = :organizationId")
    List<InventoryItem> findBySkuIgnoreCaseAndOrganizationIdForUpdate(
            @Param("sku") String sku, @Param("organizationId") String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InventoryItem i WHERE i.id = :id AND i.organizationId = :organizationId")
    Optional<InventoryItem> findByIdAndOrganizationIdForUpdate(
            @Param("id") Long id, @Param("organizationId") String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InventoryItem i WHERE i.id IN :ids AND i.organizationId = :organizationId ORDER BY i.id ASC")
    List<InventoryItem> findByIdsAndOrganizationIdForUpdate(
            @Param("ids") List<Long> ids, @Param("organizationId") String organizationId);

    Page<InventoryItem> findByOrganizationIdAndCategory(
            String organizationId, Category category, Pageable pageable);

    Page<InventoryItem> findByOrganizationIdAndStockStatus(
            String organizationId, StockStatus stockStatus, Pageable pageable);

    List<InventoryItem> findByOrganizationIdAndStockStatus(String organizationId, StockStatus stockStatus);

    long countByOrganizationIdAndStockStatus(String organizationId, StockStatus stockStatus);

    long countByOrganizationId(String organizationId);

    @Query("SELECT i FROM InventoryItem i WHERE i.organizationId = :organizationId AND ("
           + "LOWER(i.sku) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(i.name) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(i.warehouse) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!')")
    Page<InventoryItem> searchByKeywordAndOrganizationId(
            @Param("keyword") String keyword,
            @Param("organizationId") String organizationId,
            Pageable pageable);
}
