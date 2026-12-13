package com.example.demo.controller;

import com.example.demo.dto.InventoryImportRowRequest;
import com.example.demo.dto.LocationUpsertRequest;
import com.example.demo.dto.MasterDataImportResponse;
import com.example.demo.dto.VehicleUpsertRequest;
import com.example.demo.service.IdempotencyService;
import com.example.demo.service.MasterDataImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Validated
@RequestMapping("/api/admin/master-data")
@Tag(name = "Master Data Import", description = "Production onboarding for locations, vehicles, and inventory")
public class AdminMasterDataController {

    private final MasterDataImportService importService;
    private final ObjectProvider<IdempotencyService> idempotencyServiceProvider;

    public AdminMasterDataController(MasterDataImportService importService,
                                     ObjectProvider<IdempotencyService> idempotencyServiceProvider) {
        this.importService = importService;
        this.idempotencyServiceProvider = idempotencyServiceProvider;
    }

    @PostMapping(value = "/locations/import", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Bulk import or upsert logistics hubs via JSON")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MasterDataImportResponse> importLocationsJson(
            @RequestBody List<@Valid LocationUpsertRequest> rows,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return executeIdempotentImport(idempotencyKey, "/api/admin/master-data/locations/import",
                rows, () -> importService.importLocations(rows));
    }

    @PostMapping(value = "/locations/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Bulk import or upsert logistics hubs via CSV")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MasterDataImportResponse> importLocationsCsv(
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        List<LocationUpsertRequest> rows = importService.parseLocationsCsv(file);
        return executeIdempotentImport(idempotencyKey, "/api/admin/master-data/locations/import",
                rows, () -> importService.importLocations(rows));
    }

    @PostMapping(value = "/vehicles/import", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Bulk import fleet vehicles via JSON")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<MasterDataImportResponse> importVehiclesJson(
            @RequestBody List<@Valid VehicleUpsertRequest> rows,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return executeIdempotentImport(idempotencyKey, "/api/admin/master-data/vehicles/import",
                rows, () -> importService.importVehicles(rows));
    }

    @PostMapping(value = "/vehicles/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Bulk import fleet vehicles via CSV")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<MasterDataImportResponse> importVehiclesCsv(
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        List<VehicleUpsertRequest> rows = importService.parseVehiclesCsv(file);
        return executeIdempotentImport(idempotencyKey, "/api/admin/master-data/vehicles/import",
                rows, () -> importService.importVehicles(rows));
    }

    @PostMapping(value = "/inventory/import", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Bulk import inventory SKUs via JSON")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<MasterDataImportResponse> importInventoryJson(
            @RequestBody List<@Valid InventoryImportRowRequest> rows,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return executeIdempotentImport(idempotencyKey, "/api/admin/master-data/inventory/import",
                rows, () -> importService.importInventory(rows));
    }

    @PostMapping(value = "/inventory/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Bulk import inventory SKUs via CSV")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<MasterDataImportResponse> importInventoryCsv(
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        List<InventoryImportRowRequest> rows = importService.parseInventoryCsv(file);
        return executeIdempotentImport(idempotencyKey, "/api/admin/master-data/inventory/import",
                rows, () -> importService.importInventory(rows));
    }

    private ResponseEntity<MasterDataImportResponse> executeIdempotentImport(
            String idempotencyKey,
            String path,
            Object payload,
            java.util.function.Supplier<MasterDataImportResponse> action) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "POST",
                    path,
                    payload,
                    MasterDataImportResponse.class,
                    action);
        }
        return ResponseEntity.ok(action.get());
    }
}
