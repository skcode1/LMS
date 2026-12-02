package com.example.demo.controller;

import com.example.demo.entity.TelemetryEvent;
import com.example.demo.entity.TelemetryEvent.Type;
import com.example.demo.repository.TelemetryEventRepository;
import com.example.demo.telemetry.TelemetryPublisher;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.NotBlank;

@RestController
@RequestMapping("/api/telemetry")
@Tag(name = "Telemetry", description = "Telemetry event ingestion")
@Validated
public class TelemetryController {

    private final TelemetryPublisher publisher;
    private final TelemetryEventRepository repository;

    public TelemetryController(TelemetryPublisher publisher, TelemetryEventRepository repository) {
        this.publisher = publisher;
        this.repository = repository;
    }

    public static class TelemetryRequest {
        @NotBlank
        private String type;
        @NotBlank
        private String description;
        private String entityId;

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getEntityId() { return entityId; }
        public void setEntityId(String entityId) { this.entityId = entityId; }
    }

    @PostMapping
    @Operation(summary = "Publish a telemetry event")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<Void> publish(@Valid @RequestBody TelemetryRequest request) {
        Type type;
        try {
            type = Type.valueOf(request.getType().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid telemetry type: " + request.getType());
        }
        TelemetryEvent event = new TelemetryEvent(type, request.getDescription(), request.getEntityId());
        repository.save(event);
        publisher.publish(type.name(), request.getDescription(), request.getEntityId());
        return ResponseEntity.ok().build();
    }
}
