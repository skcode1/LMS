package com.example.demo.repository;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.InventoryItem.Category;
import com.example.demo.entity.InventoryItem.StockStatus;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface InventoryItemRepository extends JpaRepository<InventoryItem, Long> {

    boolean existsBySku(String sku);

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
