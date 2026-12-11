package com.example.demo.repository;

import com.example.demo.entity.TelemetryEvent;
import com.example.demo.entity.TelemetryEvent.Type;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface TelemetryEventRepository extends JpaRepository<TelemetryEvent, Long> {

    List<TelemetryEvent> findByType(Type type);

    @Query("SELECT t FROM TelemetryEvent t WHERE t.timestamp >= :since ORDER BY t.timestamp DESC")
    List<TelemetryEvent> findSince(@Param("since") Instant since);

    List<TelemetryEvent> findTop50ByOrderByTimestampDesc();

    List<TelemetryEvent> findTop20ByEntityIdAndSpeedKmhIsNotNullOrderByTimestampDesc(String entityId);

    List<TelemetryEvent> findByOrganizationIdAndType(String organizationId, Type type);

    @Query("SELECT t FROM TelemetryEvent t WHERE t.organizationId = :organizationId AND t.timestamp >= :since ORDER BY t.timestamp DESC")
    List<TelemetryEvent> findSinceByOrganizationId(
            @Param("organizationId") String organizationId, @Param("since") Instant since);

    List<TelemetryEvent> findTop50ByOrganizationIdOrderByTimestampDesc(String organizationId);

    List<TelemetryEvent> findTop20ByOrganizationIdAndEntityIdAndSpeedKmhIsNotNullOrderByTimestampDesc(
            String organizationId, String entityId);
}
