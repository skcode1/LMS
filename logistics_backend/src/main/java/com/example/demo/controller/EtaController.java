package com.example.demo.controller;

import com.example.demo.dto.EtaResult;
import com.example.demo.dto.EtaSimulationRequest;
import com.example.demo.service.MonteCarloEtaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eta")
@Tag(name = "ETA", description = "Monte Carlo ETA simulation")
public class EtaController {

    private final MonteCarloEtaService etaService;

    public EtaController(MonteCarloEtaService etaService) {
        this.etaService = etaService;
    }

    @PostMapping("/simulate")
    @Operation(summary = "Run Monte Carlo ETA simulation")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<EtaResult> simulate(@Valid @RequestBody EtaSimulationRequest request) {
        return ResponseEntity.ok(etaService.simulate(request));
    }
}
