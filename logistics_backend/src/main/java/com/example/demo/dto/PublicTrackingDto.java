package com.example.demo.dto;

import java.time.Instant;

/**
 * Sanitized public receiver-facing tracking DTO exposing transit progress without
 * sequential DB IDs, driver PII, vehicle identifiers, customer names, or tenant IDs.
 */
public record PublicTrackingDto(
        String trackingToken,
        String status,
        Integer progress,
        String originCity,
        String destinationCity,
        Instant lastUpdatedAt
) {
}
