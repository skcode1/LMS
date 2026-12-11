package com.example.demo.repository;

import com.example.demo.entity.Location;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LocationRepository extends JpaRepository<Location, Long> {

    Optional<Location> findByCityIgnoreCase(String city);

    Optional<Location> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    List<Location> findByOrganizationId(String organizationId);

    Optional<Location> findByCityIgnoreCaseAndOrganizationId(String city, String organizationId);

    Optional<Location> findByCodeIgnoreCaseAndOrganizationId(String code, String organizationId);

    boolean existsByCodeIgnoreCaseAndOrganizationId(String code, String organizationId);

    long countByOrganizationId(String organizationId);
}
