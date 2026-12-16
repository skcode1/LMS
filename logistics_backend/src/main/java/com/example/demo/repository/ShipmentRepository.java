package com.example.demo.repository;

import com.example.demo.entity.Shipment;
import com.example.demo.entity.Shipment.Status;
import jakarta.persistence.LockModeType;
import java.util.Collection;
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
public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    boolean existsByShipmentCode(String shipmentCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shipment s WHERE s.id = :id")
    Optional<Shipment> findByIdForUpdate(@Param("id") Long id);

    Page<Shipment> findByStatus(Status status, Pageable pageable);

    List<Shipment> findByStatus(Status status);

    long countByStatus(Status status);

    long countByStatusIn(List<Status> statuses);

    @Query("SELECT s FROM Shipment s WHERE LOWER(s.origin) LIKE LOWER(CONCAT('%', :keyword, '%')) "
           + "OR LOWER(s.destination) LIKE LOWER(CONCAT('%', :keyword, '%')) "
           + "OR LOWER(s.shipmentCode) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<Shipment> searchByKeyword(@Param("keyword") String keyword, Pageable pageable);

    boolean existsByShipmentCodeAndOrganizationId(String shipmentCode, String organizationId);

    Optional<Shipment> findByIdAndOrganizationId(Long id, String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shipment s WHERE s.id = :id AND s.organizationId = :organizationId")
    Optional<Shipment> findByIdAndOrganizationIdForUpdate(
            @Param("id") Long id, @Param("organizationId") String organizationId);

    List<Shipment> findByOrganizationId(String organizationId);

    Page<Shipment> findByOrganizationId(String organizationId, Pageable pageable);

    Page<Shipment> findByOrganizationIdAndStatus(String organizationId, Status status, Pageable pageable);

    List<Shipment> findByOrganizationIdAndStatus(String organizationId, Status status);

    long countByOrganizationIdAndStatus(String organizationId, Status status);

    long countByOrganizationId(String organizationId);

    long countByOrganizationIdAndStatusIn(String organizationId, List<Status> statuses);

    @Query("SELECT s FROM Shipment s WHERE s.organizationId = :organizationId AND ("
           + "LOWER(s.origin) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(s.destination) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(s.shipmentCode) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!')")
    Page<Shipment> searchByKeywordAndOrganizationId(
            @Param("keyword") String keyword,
            @Param("organizationId") String organizationId,
            Pageable pageable);

    Optional<Shipment> findByOrderIdAndOrganizationId(Long orderId, String organizationId);

    List<Shipment> findByOrganizationIdAndIdIn(String organizationId, Collection<Long> ids);

    List<Shipment> findByOrganizationIdAndOrderIdIn(String organizationId, Collection<Long> orderIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shipment s WHERE s.order.id = :orderId AND s.organizationId = :organizationId")
    Optional<Shipment> findByOrderIdAndOrganizationIdForUpdate(
            @Param("orderId") Long orderId, @Param("organizationId") String organizationId);

    Optional<Shipment> findByIdAndOrganizationIdAndOwnerUserId(
            Long id, String organizationId, Long ownerUserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shipment s WHERE s.id = :id AND s.organizationId = :organizationId AND s.ownerUserId = :ownerUserId")
    Optional<Shipment> findByIdAndOrganizationIdAndOwnerUserIdForUpdate(
            @Param("id") Long id, @Param("organizationId") String organizationId, @Param("ownerUserId") Long ownerUserId);

    Page<Shipment> findByOrganizationIdAndOwnerUserId(
            String organizationId, Long ownerUserId, Pageable pageable);

    Page<Shipment> findByOrganizationIdAndOwnerUserIdAndStatus(
            String organizationId, Long ownerUserId, Status status, Pageable pageable);

    long countByOrganizationIdAndOwnerUserIdAndStatus(String organizationId, Long ownerUserId, Status status);

    long countByOrganizationIdAndOwnerUserIdAndStatusIn(
            String organizationId, Long ownerUserId, List<Status> statuses);

    @Query("SELECT s FROM Shipment s WHERE s.organizationId = :organizationId AND s.ownerUserId = :ownerUserId AND ("
           + "LOWER(s.origin) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(s.destination) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' "
           + "OR LOWER(s.shipmentCode) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!')")
    Page<Shipment> searchByKeywordAndOrganizationIdAndOwnerUserId(
            @Param("keyword") String keyword,
            @Param("organizationId") String organizationId,
            @Param("ownerUserId") Long ownerUserId,
            Pageable pageable);

    @Query("SELECT s FROM Shipment s LEFT JOIN FETCH s.order "
           + "WHERE s.organizationId = :organizationId AND s.ownerUserId = :ownerUserId")
    List<Shipment> findAllByOrganizationIdAndOwnerUserIdWithOrder(
            @Param("organizationId") String organizationId,
            @Param("ownerUserId") Long ownerUserId);
}
