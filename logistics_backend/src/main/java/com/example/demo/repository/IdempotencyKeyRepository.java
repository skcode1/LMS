package com.example.demo.repository;

import com.example.demo.entity.IdempotencyKey;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {

    Optional<IdempotencyKey> findByActorEmailAndEndpointAndIdempotencyKey(
            String actorEmail, String endpoint, String idempotencyKey);

    void deleteByExpiresAtBefore(Instant cutoff);
}
