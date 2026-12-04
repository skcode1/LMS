package com.example.demo.repository;

import com.example.demo.entity.Shipment;
import com.example.demo.entity.Shipment.Status;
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
}
