package com.example.demo.repository;

import com.example.demo.entity.DeliveryPartner;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface DeliveryPartnerRepository extends JpaRepository<DeliveryPartner, Long> {

    List<DeliveryPartner> findByOrganizationIdOrderByNameAsc(String organizationId);

    List<DeliveryPartner> findByOrganizationIdAndActiveTrueOrderByNameAsc(String organizationId);

    Optional<DeliveryPartner> findByIdAndOrganizationId(Long id, String organizationId);

    Optional<DeliveryPartner> findByPartnerCodeAndOrganizationId(String partnerCode, String organizationId);

    boolean existsByPartnerCodeAndOrganizationId(String partnerCode, String organizationId);

    long countByOrganizationId(String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT dp FROM DeliveryPartner dp WHERE dp.id = :id AND dp.organizationId = :orgId")
    Optional<DeliveryPartner> findByIdAndOrganizationIdForUpdate(@Param("id") Long id, @Param("orgId") String orgId);
}
