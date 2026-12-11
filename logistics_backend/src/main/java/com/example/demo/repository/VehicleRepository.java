package com.example.demo.repository;

import com.example.demo.entity.Vehicle;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface VehicleRepository extends JpaRepository<Vehicle, Long> {

    Optional<Vehicle> findByVehicleCode(String vehicleCode);

    Optional<Vehicle> findByVehicleCodeIgnoreCase(String vehicleCode);

    Optional<Vehicle> findByRegistrationNumberIgnoreCase(String registrationNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM Vehicle v WHERE v.vehicleCode = :vehicleCode")
    Optional<Vehicle> findByVehicleCodeForUpdate(@Param("vehicleCode") String vehicleCode);

    List<Vehicle> findByOrganizationId(String organizationId);

    Optional<Vehicle> findByVehicleCodeAndOrganizationId(String vehicleCode, String organizationId);

    Optional<Vehicle> findByVehicleCodeIgnoreCaseAndOrganizationId(String vehicleCode, String organizationId);

    Optional<Vehicle> findByRegistrationNumberIgnoreCaseAndOrganizationId(
            String registrationNumber, String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM Vehicle v WHERE v.vehicleCode = :vehicleCode AND v.organizationId = :organizationId")
    Optional<Vehicle> findByVehicleCodeAndOrganizationIdForUpdate(
            @Param("vehicleCode") String vehicleCode, @Param("organizationId") String organizationId);

    long countByOrganizationId(String organizationId);
}
