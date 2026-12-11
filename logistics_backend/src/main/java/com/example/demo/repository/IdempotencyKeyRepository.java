package com.example.demo.repository;

import com.example.demo.entity.IdempotencyKey;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {

    Optional<IdempotencyKey> findByIdempotencyKeyAndActorEmailAndHttpMethodAndRequestPath(
            String idempotencyKey, String actorEmail, String httpMethod, String requestPath);

    Optional<IdempotencyKey> findByOrganizationIdAndIdempotencyKeyAndActorEmailAndHttpMethodAndRequestPath(
            String organizationId, String idempotencyKey, String actorEmail, String httpMethod, String requestPath);

    long deleteByExpiresAtBefore(Instant cutoff);
}
