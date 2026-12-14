package com.example.demo.repository;

import com.example.demo.entity.Order;
import com.example.demo.entity.Order.Status;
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
public interface OrderRepository extends JpaRepository<Order, Long> {

    boolean existsByOrderReference(String orderReference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    Page<Order> findByStatus(Status status, Pageable pageable);

    List<Order> findByStatus(Status status);

    long countByStatus(Status status);

    @Query("SELECT o FROM Order o WHERE LOWER(o.customer) LIKE LOWER(CONCAT('%', :keyword, '%')) "
           + "OR LOWER(o.location) LIKE LOWER(CONCAT('%', :keyword, '%')) "
           + "OR LOWER(o.orderReference) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<Order> searchByKeyword(@Param("keyword") String keyword, Pageable pageable);

    boolean existsByOrderReferenceAndOrganizationId(String orderReference, String organizationId);

    Optional<Order> findByOrderReferenceAndOrganizationId(String orderReference, String organizationId);

    Optional<Order> findByIdAndOrganizationId(Long id, String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id AND o.organizationId = :organizationId")
    Optional<Order> findByIdAndOrganizationIdForUpdate(
            @Param("id") Long id, @Param("organizationId") String organizationId);

    List<Order> findByOrganizationId(String organizationId);

    Page<Order> findByOrganizationId(String organizationId, Pageable pageable);

    Page<Order> findByOrganizationIdAndStatus(String organizationId, Status status, Pageable pageable);

    List<Order> findByOrganizationIdAndStatus(String organizationId, Status status);

    long countByOrganizationIdAndStatus(String organizationId, Status status);

    long countByOrganizationId(String organizationId);

    @Query("SELECT o FROM Order o WHERE o.organizationId = :organizationId AND ("
           + "LOWER(o.customer) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(o.location) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(o.orderReference) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!')")
    Page<Order> searchByKeywordAndOrganizationId(
            @Param("keyword") String keyword,
            @Param("organizationId") String organizationId,
            Pageable pageable);

    Optional<Order> findByIdAndOrganizationIdAndOwnerUserId(
            Long id, String organizationId, Long ownerUserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id AND o.organizationId = :organizationId AND o.ownerUserId = :ownerUserId")
    Optional<Order> findByIdAndOrganizationIdAndOwnerUserIdForUpdate(
            @Param("id") Long id, @Param("organizationId") String organizationId, @Param("ownerUserId") Long ownerUserId);

    Page<Order> findByOrganizationIdAndOwnerUserId(
            String organizationId, Long ownerUserId, Pageable pageable);

    Page<Order> findByOrganizationIdAndOwnerUserIdAndStatus(
            String organizationId, Long ownerUserId, Status status, Pageable pageable);

    long countByOrganizationIdAndOwnerUserId(String organizationId, Long ownerUserId);

    long countByOrganizationIdAndOwnerUserIdAndStatus(String organizationId, Long ownerUserId, Status status);

    @Query("SELECT o FROM Order o WHERE o.organizationId = :organizationId AND o.ownerUserId = :ownerUserId AND ("
           + "LOWER(o.customer) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(o.location) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(o.orderReference) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!')")
    Page<Order> searchByKeywordAndOrganizationIdAndOwnerUserId(
            @Param("keyword") String keyword,
            @Param("organizationId") String organizationId,
            @Param("ownerUserId") Long ownerUserId,
            Pageable pageable);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.items oi LEFT JOIN FETCH oi.inventoryItem "
           + "WHERE o.organizationId = :organizationId AND o.ownerUserId = :ownerUserId "
           + "ORDER BY o.createdAt DESC")
    List<Order> findAllByOrganizationIdAndOwnerUserIdWithItems(
            @Param("organizationId") String organizationId,
            @Param("ownerUserId") Long ownerUserId);

    @Query("SELECT o.status, COUNT(o), COALESCE(SUM(o.quantity), 0) "
           + "FROM Order o WHERE o.organizationId = :organizationId "
           + "GROUP BY o.status")
    List<Object[]> summarizeByStatusForOrganization(@Param("organizationId") String organizationId);

    @Query("SELECT o.status, COUNT(o), COALESCE(SUM(o.quantity), 0) "
           + "FROM Order o WHERE o.organizationId = :organizationId AND o.ownerUserId = :ownerUserId "
           + "GROUP BY o.status")
    List<Object[]> summarizeByStatusForCustomer(
            @Param("organizationId") String organizationId,
            @Param("ownerUserId") Long ownerUserId);
}
